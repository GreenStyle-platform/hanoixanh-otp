package org.opentripplanner.osm.tagmapping;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.street.model.StreetTraversalPermission.ALL;
import static org.opentripplanner.street.model.StreetTraversalPermission.CAR;
import static org.opentripplanner.street.model.StreetTraversalPermission.NONE;
import static org.opentripplanner.street.model.StreetTraversalPermission.PEDESTRIAN;
import static org.opentripplanner.street.model.StreetTraversalPermission.PEDESTRIAN_AND_BICYCLE;

import org.junit.jupiter.api.Test;
import org.opentripplanner.ext.vehicleparking.hanoi.HanoiMotorbikeParkingDataSource;
import org.opentripplanner.ext.vehicleparking.hanoi.HanoiMotorbikeParkingUpdaterParameters;
import org.opentripplanner.osm.model.OsmWay;
import org.opentripplanner.osm.model.TraverseDirection;
import org.opentripplanner.osm.wayproperty.WayPropertySet;
import org.opentripplanner.osm.wayproperty.specifier.NarrowRoadWidthSpecifier;
import org.opentripplanner.service.vehicleparking.model.VehicleParking;

/**
 * [Hanoi Phase 1] Bộ test JUnit 5 kiểm chứng {@link HanoiMapper}, {@link NarrowRoadWidthSpecifier}
 * và hàm nhận diện cầu thang cầu vượt/nhà ga {@link OsmWay#isTransitOrFootbridgeStairs()}.
 */
public class HanoiMapperTest {

  private static final WayPropertySet WPS = new HanoiMapper().buildWayPropertySet();

  /** Kiểm tra enum OsmTagMapperSource.HANOI khởi tạo đúng HanoiMapper. */
  @Test
  void osmTagMapperSourceResolvesHanoiMapper() {
    assertInstanceOf(HanoiMapper.class, OsmTagMapperSource.HANOI.getInstance());
  }

  /** Kiểm tra ngõ hẹp (service=alley, living_street) chặn ô tô nhưng giữ đi bộ & 2 bánh. */
  @Test
  void blocksCarsOnAlleysAndLivingStreetsUnlessExplicitlyAllowed() {
    var alley = OsmWay.of().withTag("highway", "service").withTag("service", "alley").build();
    assertEquals(PEDESTRIAN_AND_BICYCLE, WPS.getDataForEntity(alley).getPermission());

    var livingStreet = OsmWay.of().withTag("highway", "living_street").build();
    assertEquals(PEDESTRIAN_AND_BICYCLE, WPS.getDataForEntity(livingStreet).getPermission());

    var explicitCarLivingStreet = OsmWay.of()
      .withTag("highway", "living_street")
      .withTag("motorcar", "yes")
      .build();
    assertEquals(ALL, WPS.getDataForEntity(explicitCarLivingStreet).getPermission());
  }

  /** Kiểm tra parser width/maxwidth đa đơn vị và gỡ quyền CAR khi nhỏ hơn ngưỡng 2.7m / 2.3m. */
  @Test
  void removesCarPermissionOnNarrowResidentialRoadsUsingWidthAndMaxwidth() {
    assertEquals(2.2, NarrowRoadWidthSpecifier.parseWidthMeters("2.2").orElseThrow(), 0.001);
    assertEquals(2.2, NarrowRoadWidthSpecifier.parseWidthMeters("2,2 m").orElseThrow(), 0.001);
    assertEquals(2.2, NarrowRoadWidthSpecifier.parseWidthMeters("220 cm").orElseThrow(), 0.001);
    assertEquals(1.8, NarrowRoadWidthSpecifier.parseWidthMeters("1800mm").orElseThrow(), 0.001);
    assertTrue(NarrowRoadWidthSpecifier.parseWidthMeters("invalid").isEmpty());

    var narrow21m = OsmWay.of().withTag("highway", "residential").withTag("width", "2.1").build();
    assertEquals(PEDESTRIAN_AND_BICYCLE, WPS.getDataForEntity(narrow21m).getPermission());

    var narrow220cm = OsmWay.of()
      .withTag("highway", "unclassified")
      .withTag("width", "220 cm")
      .build();
    assertEquals(PEDESTRIAN_AND_BICYCLE, WPS.getDataForEntity(narrow220cm).getPermission());

    var narrowMaxwidth = OsmWay.of()
      .withTag("highway", "service")
      .withTag("maxwidth", "2.0 m")
      .build();
    assertEquals(PEDESTRIAN_AND_BICYCLE, WPS.getDataForEntity(narrowMaxwidth).getPermission());

    var wideResidential = OsmWay.of()
      .withTag("highway", "residential")
      .withTag("width", "4.5 m")
      .build();
    assertEquals(ALL, WPS.getDataForEntity(wideResidential).getPermission());
  }

  /** Kiểm tra phân làn Vành đai 3 (motorroad=yes), Cầu Long Biên (motorcar=no), và BRT busway. */
  @Test
  void enforcesMotorroadLongBienBridgeAndBuswayRules() {
    // Vành đai 3 trên cao / cao tốc đô thị (motorroad=yes) -> chỉ CAR
    var ringRoad3 = OsmWay.of().withTag("highway", "trunk").withTag("motorroad", "yes").build();
    assertEquals(CAR, WPS.getDataForEntity(ringRoad3).getPermission());

    // Cầu Long Biên -> cấm ô tô, giữ xe thô sơ & đi bộ
    var longBien = OsmWay.of()
      .withTag("highway", "secondary")
      .withTag("bridge", "yes")
      .withTag("motorcar", "no")
      .withTag("bicycle", "yes")
      .withTag("foot", "yes")
      .build();
    assertEquals(PEDESTRIAN_AND_BICYCLE, WPS.getDataForEntity(longBien).getPermission());

    // Làn dành riêng BRT -> không mở cho xe cá nhân
    var brtBusway = OsmWay.of().withTag("highway", "busway").build();
    assertEquals(NONE, WPS.getDataForEntity(brtBusway).getPermission());
  }

  /** Kiểm tra bảng tốc độ nội đô Hà Nội và hệ số an toàn đi bộ (cầu vượt/hầm/đường thiếu vỉa hè). */
  @Test
  void appliesHanoiRealisticCarSpeedsAndWalkSafetyFactors() {
    assertEquals(
      22.2f,
      WPS.getCarSpeedForWay(
        OsmWay.of().withTag("highway", "motorway").build(),
        TraverseDirection.DIRECTIONLESS
      ),
      0.01f
    );
    assertEquals(
      11.1f,
      WPS.getCarSpeedForWay(
        OsmWay.of().withTag("highway", "trunk").build(),
        TraverseDirection.DIRECTIONLESS
      ),
      0.01f
    );
    assertEquals(
      7.8f,
      WPS.getCarSpeedForWay(
        OsmWay.of().withTag("highway", "primary").build(),
        TraverseDirection.DIRECTIONLESS
      ),
      0.01f
    );
    assertEquals(
      6.7f,
      WPS.getCarSpeedForWay(
        OsmWay.of().withTag("highway", "secondary").build(),
        TraverseDirection.DIRECTIONLESS
      ),
      0.01f
    );
    assertEquals(
      5.5f,
      WPS.getCarSpeedForWay(
        OsmWay.of().withTag("highway", "tertiary").build(),
        TraverseDirection.DIRECTIONLESS
      ),
      0.01f
    );
    assertEquals(
      4.2f,
      WPS.getCarSpeedForWay(
        OsmWay.of().withTag("highway", "residential").build(),
        TraverseDirection.DIRECTIONLESS
      ),
      0.01f
    );

    var footbridge = OsmWay.of().withTag("highway", "footway").withTag("bridge", "yes").build();
    assertEquals(PEDESTRIAN, WPS.getDataForEntity(footbridge).getPermission());
    assertEquals(0.85, WPS.getDataForEntity(footbridge).walkSafety(), 0.01);

    var underpass = OsmWay.of().withTag("highway", "footway").withTag("tunnel", "yes").build();
    assertEquals(0.85, WPS.getDataForEntity(underpass).walkSafety(), 0.01);

    var primaryNoSidewalk = OsmWay.of()
      .withTag("highway", "primary")
      .withTag("sidewalk", "no")
      .build();
    assertEquals(3.5, WPS.getDataForEntity(primaryNoSidewalk).walkSafety(), 0.01);
  }

  /** Kiểm tra phân biệt cầu thang cầu vượt/hầm/nhà ga với cầu thang thường và thang cuốn. */
  @Test
  void identifiesTransitAndFootbridgeStairs() {
    var regularSteps = OsmWay.of().withTag("highway", "steps").build();
    assertTrue(regularSteps.isStairs());
    assertFalse(regularSteps.isTransitOrFootbridgeStairs());

    var footbridgeSteps = OsmWay.of().withTag("highway", "steps").withTag("bridge", "yes").build();
    assertTrue(footbridgeSteps.isStairs());
    assertTrue(footbridgeSteps.isTransitOrFootbridgeStairs());

    var underpassSteps = OsmWay.of().withTag("highway", "steps").withTag("tunnel", "yes").build();
    assertTrue(underpassSteps.isTransitOrFootbridgeStairs());

    var metroStationSteps = OsmWay.of()
      .withTag("highway", "steps")
      .withTag("indoor", "yes")
      .build();
    assertTrue(metroStationSteps.isTransitOrFootbridgeStairs());

    var elevatedLayerSteps = OsmWay.of().withTag("highway", "steps").withTag("layer", "1").build();
    assertTrue(elevatedLayerSteps.isTransitOrFootbridgeStairs());

    var escalator = OsmWay.of()
      .withTag("highway", "steps")
      .withTag("conveying", "yes")
      .withTag("indoor", "yes")
      .build();
    assertFalse(escalator.isStairs());
    assertFalse(escalator.isTransitOrFootbridgeStairs());
  }

  /**
   * [Hanoi Phase 3] Kiểm tra logic nhận diện đường cấm xe máy 2 bánh có động cơ
   * ({@link OsmWay#isMotorbikeDisallowed()}) và nạp dữ liệu 26 bãi gửi xe máy P&amp;R Hà Nội.
   */
  @Test
  void identifiesMotorbikeDisallowedWaysAndLoadsHanoiParkingGeoJson() {
    // Vành đai 3 trên cao / đường dành riêng ô tô -> cấm xe máy.
    var ringRoad3 = OsmWay.of().withTag("highway", "trunk").withTag("motorroad", "yes").build();
    assertTrue(ringRoad3.isMotorbikeDisallowed());

    // Đường dạo bộ công viên, phố đi bộ, làn xe đạp -> cấm xe máy.
    assertTrue(OsmWay.of().withTag("highway", "footway").build().isMotorbikeDisallowed());
    assertTrue(OsmWay.of().withTag("highway", "pedestrian").build().isMotorbikeDisallowed());
    assertTrue(OsmWay.of().withTag("highway", "cycleway").build().isMotorbikeDisallowed());

    // Ngõ hẹp, đường dân sinh, đường trục chính và Cầu Long Biên (motorcycle=yes) -> cho xe máy.
    assertFalse(
      OsmWay.of()
        .withTag("highway", "service")
        .withTag("service", "alley")
        .build()
        .isMotorbikeDisallowed()
    );
    assertFalse(
      OsmWay.of()
        .withTag("highway", "primary")
        .withTag("bicycle", "no")
        .build()
        .isMotorbikeDisallowed()
    );
    assertFalse(
      OsmWay.of()
        .withTag("highway", "secondary")
        .withTag("motorcar", "no")
        .withTag("motorcycle", "yes")
        .build()
        .isMotorbikeDisallowed()
    );

    // Kiểm tra nạp đủ bãi giữ xe máy quanh Metro 2A, Tuyến 3 và các Hub lớn từ GeoJSON mặc định.
    var ds = new HanoiMotorbikeParkingDataSource(
      new HanoiMotorbikeParkingUpdaterParameters(
        "hanoi-pr",
        null,
        "hanoi_pr",
        java.time.Duration.ofMinutes(15)
      )
    );
    assertTrue(ds.update());
    var lots = ds.getUpdates();
    assertTrue(lots.size() >= 25);
    assertTrue(lots.stream().allMatch(VehicleParking::hasMotorbikePlaces));
    assertTrue(lots.stream().noneMatch(VehicleParking::hasBicyclePlaces));
    assertTrue(lots.stream().noneMatch(VehicleParking::hasCarPlaces));
    assertTrue(
      lots
        .stream()
        .allMatch(
          vp ->
            vp.getCapacity() != null &&
            vp.getCapacity().getMotorbikeSpaces() != null &&
            vp.getCapacity().getBicycleSpaces() == null &&
            vp.getMotorbikeFeeVnd() == 5000
        )
    );
  }
}
