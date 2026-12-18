package org.opentripplanner.street.model.edge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.core.model.id.FeedScopedIdFactory.id;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.impl.PackedCoordinateSequence;
import org.opentripplanner.core.model.i18n.NonLocalizedString;
import org.opentripplanner.service.vehicleparking.model.VehicleParking;
import org.opentripplanner.service.vehicleparking.model.VehicleParkingSpaces;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.StreetModelFactory;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.vertex.SplitterVertex;
import org.opentripplanner.street.model.vertex.StreetVertex;
import org.opentripplanner.street.model.vertex.VehicleParkingEntranceVertex;
import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.street.search.TraverseModeSet;
import org.opentripplanner.street.search.request.StreetSearchRequest;
import org.opentripplanner.street.search.state.State;

/**
 * [Hanoi Phase 3] Bộ test JUnit 5 kiểm chứng kiến trúc tách biệt thực thể
 * {@link TraverseMode#MOTORBIKE}, quyền bit 12 và bãi giữ xe máy riêng biệt:
 * <ul>
 *   <li>Bit 12 ({@code isMotorbikeDisallowed}) và {@link TraverseModeSet} chặn cao tốc/vỉa hè/cycleway
 *   nhưng cho phép ngõ hẹp và cầu vượt nhẹ.</li>
 *   <li>{@code MOTORBIKE_TO_PARK} chạy bằng thực thể {@link TraverseMode#MOTORBIKE} độc lập
 *   (tốc độ 26–32 km/h trục chính, 16.2–20 km/h trong ngõ, miễn suy giảm độ dốc, tuân thủ
 *   {@code MOTOR_VEHICLE_NOTHRUTRAFFIC}).</li>
 *   <li>Bãi giữ xe máy ({@code motorbikePlaces=true, bicyclePlaces=false}) tách sạch khỏi bãi xe đạp:
 *   chấp nhận {@code MOTORBIKE_TO_PARK} (180s, cost vật lý 0s) nhưng từ chối {@code BIKE_TO_PARK}
 *   và kiểm tra đúng chỗ trống {@code motorbikeSpaces}.</li>
 * </ul>
 */
class HanoiMotorbikeTraversalTest {

  private static final GeometryFactory GF = new GeometryFactory();

  @Test
  void motorbikeTraversesAlleyAndCarFlyoverButBlockedByBit12() {
    StreetVertex v1 = StreetModelFactory.intersectionVertex("v1", 105.820, 21.020);
    StreetVertex v2 = StreetModelFactory.intersectionVertex("v2", 105.822, 21.020);
    LineString geom = GF.createLineString(new Coordinate[] {
      new Coordinate(105.820, 21.020),
      new Coordinate(105.822, 21.020),
    });

    // Ngõ hẹp Hà Nội: chỉ PEDESTRIAN_AND_BICYCLE, bit 12 = false -> xe máy đi qua được.
    StreetEdge alley = new StreetEdgeBuilder<>()
      .withFromVertex(v1)
      .withToVertex(v2)
      .withGeometry(geom)
      .withName("Ngo 123")
      .withMeterLength(200)
      .withPermission(StreetTraversalPermission.PEDESTRIAN_AND_BICYCLE)
      .withCarSpeed(3.6f)
      .withMotorbikeDisallowed(false)
      .buildAndConnect();
    assertTrue(alley.canTraverseMotorbike());
    assertTrue(alley.canTraverse(TraverseMode.MOTORBIKE));
    assertTrue(alley.canTraverse(new TraverseModeSet(TraverseMode.MOTORBIKE)));
    assertFalse(alley.canTraverse(TraverseMode.CAR));

    // Cầu vượt nhẹ cơ giới cấm xe đạp nhưng không cấm xe máy -> cho xe máy đi qua.
    StreetEdge lightOverpass = new StreetEdgeBuilder<>()
      .withFromVertex(v1)
      .withToVertex(v2)
      .withGeometry(geom)
      .withName("Cau vuot Thai Ha")
      .withMeterLength(300)
      .withPermission(StreetTraversalPermission.CAR)
      .withCarSpeed(7.8f)
      .withMotorbikeDisallowed(false)
      .buildAndConnect();
    assertTrue(lightOverpass.canTraverseMotorbike());
    assertTrue(lightOverpass.canTraverse(new TraverseModeSet(TraverseMode.MOTORBIKE)));
    assertFalse(lightOverpass.canTraverse(TraverseMode.BICYCLE));

    // Đường dành riêng xe đạp (cycleway, bit 12 = true): VertexLinker xe đạp link được, nhưng
    // VertexLinker xe máy (TraverseModeSet(MOTORBIKE)) phải từ chối để không nối nhầm điểm đầu!
    StreetEdge cycleway = new StreetEdgeBuilder<>()
      .withFromVertex(v1)
      .withToVertex(v2)
      .withGeometry(geom)
      .withName("Lan xe dap Ho Tay")
      .withMeterLength(200)
      .withPermission(StreetTraversalPermission.PEDESTRIAN_AND_BICYCLE)
      .withCarSpeed(3.6f)
      .withMotorbikeDisallowed(true)
      .buildAndConnect();
    assertFalse(cycleway.canTraverse(TraverseMode.MOTORBIKE));
    assertFalse(cycleway.canTraverse(new TraverseModeSet(TraverseMode.MOTORBIKE)));
    assertTrue(cycleway.canTraverse(new TraverseModeSet(TraverseMode.BICYCLE)));

    // Hạn chế đi tắt (no-thru-traffic): thực thể MOTORBIKE phải tuân theo MOTOR_VEHICLE_NOTHRUTRAFFIC,
    // không theo BICYCLE_NOTHRUTRAFFIC.
    StreetEdge residentialNoThru = new StreetEdgeBuilder<>()
      .withFromVertex(v1)
      .withToVertex(v2)
      .withGeometry(geom)
      .withName("Khu do thi cam xe co gioi di tat")
      .withMeterLength(150)
      .withPermission(StreetTraversalPermission.ALL)
      .withNoThruTrafficTraverseMode(TraverseMode.MOTORBIKE)
      .buildAndConnect();
    assertTrue(residentialNoThru.isNoThruTraffic(TraverseMode.MOTORBIKE));
    assertTrue(residentialNoThru.isNoThruTraffic(TraverseMode.CAR));
    assertFalse(residentialNoThru.isNoThruTraffic(TraverseMode.BICYCLE));

    // Cao tốc đô thị Vành đai 3 trên cao (permission=CAR, bit 12=true) -> chặn xe máy.
    StreetEdge ringRoad3 = new StreetEdgeBuilder<>()
      .withFromVertex(v1)
      .withToVertex(v2)
      .withGeometry(geom)
      .withName("Vanh dai 3 tren cao")
      .withMeterLength(500)
      .withPermission(StreetTraversalPermission.CAR)
      .withCarSpeed(22.2f)
      .withMotorbikeDisallowed(true)
      .buildAndConnect();
    assertFalse(ringRoad3.canTraverseMotorbike());

    // Bảo toàn bit 12 khi tách cạnh (split edge).
    var split = ringRoad3.splitDestructively(
      new SplitterVertex("mid", 105.821, 21.020, new NonLocalizedString("mid"))
    );
    assertTrue(split.head().isMotorbikeDisallowed());
    assertTrue(split.tail().isMotorbikeDisallowed());
  }

  @Test
  void motorbikeSpeedAndSlopeIndependence() {
    StreetVertex v1 = StreetModelFactory.intersectionVertex("v1", 105.810, 21.010);
    StreetVertex v2 = StreetModelFactory.intersectionVertex("v2", 105.815, 21.010);
    LineString geom = GF.createLineString(new Coordinate[] {
      new Coordinate(105.810, 21.010),
      new Coordinate(105.815, 21.010),
    });

    // Trục chính (carSpeed = 7.8 m/s ~28 km/h) có độ dốc cầu vượt 8% (8m trên 100m).
    var arterialBuilder = new StreetEdgeBuilder<>()
      .withFromVertex(v1)
      .withToVertex(v2)
      .withGeometry(geom)
      .withName("Nguyen Trai")
      .withMeterLength(100)
      .withPermission(StreetTraversalPermission.ALL)
      .withCarSpeed(7.8f);
    StreetElevationExtensionBuilder.of(arterialBuilder)
      .withDistanceInMeters(100)
      .withElevationProfile(
        new PackedCoordinateSequence.Double(new double[] { 0, 10, 100, 18 }, 2, 0)
      )
      .build()
      .ifPresent(arterialBuilder::withElevationExtension);
    StreetEdge arterial = arterialBuilder.buildAndConnect();

    // Tốc độ xe máy trên trục chính = min(8.9, max(7.2, 7.8 * 1.15)) = 8.9 m/s (~32 km/h).
    double arterialSpeed = arterial.calculateMotorbikeSpeed();
    assertEquals(8.9, arterialSpeed, 0.05);

    // Trong ngõ nhỏ (carSpeed = 3.6 m/s) -> tốc độ xe máy trong dải 4.5..5.6 m/s (16.2..20 km/h).
    StreetEdge alley = new StreetEdgeBuilder<>()
      .withFromVertex(v1)
      .withToVertex(v2)
      .withGeometry(geom)
      .withName("Ngo nho")
      .withMeterLength(100)
      .withPermission(StreetTraversalPermission.PEDESTRIAN_AND_BICYCLE)
      .withCarSpeed(3.6f)
      .buildAndConnect();
    assertEquals(4.5, alley.calculateMotorbikeSpeed(), 0.01);

    // Duyệt cạnh dốc bằng MOTORBIKE_TO_PARK: state dùng thực thể TraverseMode.MOTORBIKE,
    // thời gian chỉ phụ thuộc chiều dài phẳng 100m / 8.9 m/s, không bị nhân suy giảm độ dốc.
    var req = StreetSearchRequest.of().withMode(StreetMode.MOTORBIKE_TO_PARK).build();
    State s0 = State.getInitialStates(Set.of(v1), req).iterator().next();
    assertEquals(TraverseMode.MOTORBIKE, s0.currentMode());
    assertTrue(s0.currentMode().isMotorbike());
    assertFalse(s0.currentMode().isCyclingIsh());

    State[] next = arterial.traverse(s0);
    assertEquals(1, next.length);
    assertEquals(TraverseMode.MOTORBIKE, next[0].currentMode());
    double expectedSeconds = 100.0 / arterialSpeed;
    assertEquals(expectedSeconds, next[0].getElapsedTimeSeconds(), 1.0);
  }

  @Test
  void motorbikeParkingIsSeparatedFromBikeAndChecksMotorbikeSpaces() {
    var coord = new WgsCoordinate(21.0285, 105.8286);

    // Bãi chỉ dành cho ô tô -> MOTORBIKE_TO_PARK phải bị từ chối.
    var carOnlyLot = VehicleParking.of()
      .id(id("pr_car_only"))
      .name(new NonLocalizedString("Car Lot"))
      .coordinate(coord)
      .carPlaces(true)
      .bicyclePlaces(false)
      .motorbikePlaces(false)
      .entrance(b ->
        b
          .entranceId(id("pr_car_e"))
          .name(new NonLocalizedString("Car Entrance"))
          .coordinate(coord)
          .carAccessible(true)
      )
      .build();
    VehicleParkingEdge carEdge = VehicleParkingEdge.createVehicleParkingEdge(
      new VehicleParkingEntranceVertex(carOnlyLot.getEntrances().get(0))
    );
    var motorbikeReq = StreetSearchRequest.of().withMode(StreetMode.MOTORBIKE_TO_PARK).build();
    State sCarLot = State.getInitialStates(Set.of(carEdge.getFromVertex()), motorbikeReq)
      .iterator()
      .next();
    assertTrue(State.isEmpty(carEdge.traverse(sCarLot)));

    // Bãi dành riêng cho xe máy (motorbikePlaces=true, bicyclePlaces=false):
    // - MOTORBIKE_TO_PARK gửi xe thành công (tốn 180s, cost vật lý 0s, chuyển sang WALK).
    // - BIKE_TO_PARK phải bị từ chối vì bãi này không phải bãi xe đạp!
    var motorbikeLot = VehicleParking.of()
      .id(id("pr_mb_catlinh"))
      .name(new NonLocalizedString("Bai xe may Cat Linh"))
      .coordinate(coord)
      .tags(List.of(VehicleParking.MOTORBIKE_TAG))
      .motorbikePlaces(true)
      .motorbikeFeeVnd(5000)
      .bicyclePlaces(false)
      .carPlaces(false)
      .capacity(VehicleParkingSpaces.of().motorbikeSpaces(100).build())
      .availability(VehicleParkingSpaces.of().motorbikeSpaces(50).build())
      .entrance(b ->
        b
          .entranceId(id("pr_mb_e"))
          .name(new NonLocalizedString("Cong bai xe may"))
          .coordinate(coord)
          .walkAccessible(true)
      )
      .build();
    var mbEntranceVertex = new VehicleParkingEntranceVertex(motorbikeLot.getEntrances().get(0));
    VehicleParkingEdge mbEdge = VehicleParkingEdge.createVehicleParkingEdge(mbEntranceVertex);
    State sMbLot = State.getInitialStates(Set.of(mbEntranceVertex), motorbikeReq).iterator().next();
    State[] parked = mbEdge.traverse(sMbLot);
    assertEquals(1, parked.length);
    assertTrue(parked[0].isVehicleParked());
    assertEquals(TraverseMode.WALK, parked[0].currentMode());
    assertEquals(180, parked[0].getElapsedTimeSeconds());
    // VehicleParkingEdge chỉ cộng chi phí vật lý từ MotorbikeRequest.parking().cost() (= 0),
    // KHÔNG trộn tiền mặt VND vào trọng số cạnh đường bộ.
    assertEquals(0.0, parked[0].getWeight(), 0.01);

    // Xe đạp (BIKE_TO_PARK) không thể gửi vào bãi thuần xe máy.
    var bikeReq = StreetSearchRequest.of().withMode(StreetMode.BIKE_TO_PARK).build();
    State sBikeAtMbLot = State.getInitialStates(Set.of(mbEntranceVertex), bikeReq)
      .iterator()
      .next();
    assertTrue(State.isEmpty(mbEdge.traverse(sBikeAtMbLot)));

    // Nếu hết chỗ xe máy (availability.motorbikeSpaces = 0) -> MOTORBIKE_TO_PARK cũng bị từ chối.
    motorbikeLot.updateAvailability(VehicleParkingSpaces.of().motorbikeSpaces(0).build());
    assertTrue(State.isEmpty(mbEdge.traverse(sMbLot)));
  }
}
