package org.opentripplanner.routing.algorithm.raptoradapter.router.street.hanoi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.opentripplanner.core.model.i18n.NonLocalizedString;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.model.plan.Place;
import org.opentripplanner.model.plan.VertexType;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.place.nearbystopfinder.StreetNearbyStopFinder;
import org.opentripplanner.raptor.api.model.RaptorAccessEgress;
import org.opentripplanner.raptor.api.request.RaptorProfile;
import org.opentripplanner.raptor.rangeraptor.transit.AccessPaths;
import org.opentripplanner.raptor.spi.SearchDirection;
import org.opentripplanner.routing.algorithm.GraphRoutingTest;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.DefaultAccessEgress;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.RoutingAccessEgress;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.api.request.framework.TimeAndCostPenalty;
import org.opentripplanner.routing.api.request.preference.AccessEgressPreferences;
import org.opentripplanner.routing.api.request.request.StreetRequest;
import org.opentripplanner.routing.linking.LinkingContextFactory;
import org.opentripplanner.routing.linking.VertexLinkerTestFactory;
import org.opentripplanner.routing.linking.internal.VertexCreationService;
import org.opentripplanner.service.vehicleparking.model.VehicleParking;
import org.opentripplanner.service.vehicleparking.model.VehicleParkingSpaces;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.street.linking.VehicleParkingHelper;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.edge.StreetEdgeBuilder;
import org.opentripplanner.street.model.edge.VehicleParkingEdge;
import org.opentripplanner.street.model.vertex.SplitterVertex;
import org.opentripplanner.street.model.vertex.StreetVertex;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.street.model.vertex.VehicleParkingEntranceVertex;
import org.opentripplanner.street.search.request.StreetSearchRequest;
import org.opentripplanner.street.search.state.State;

/**
 * [Hanoi Phase 3] Bộ test kiểm chứng toàn diện các thuật toán lõi còn giữ lại trong Phase 3:
 * <ul>
 *   <li>{@link StopHierarchyIndex} &amp; {@link HanoiStopFilterStrategy}: cắt tỉa trạm
 *   {@code TIER_3} đối với {@code MOTORBIKE_TO_PARK}, không bị {@code MaxCountTerminationStrategy}
 *   dừng sớm trước khi tới Ga Metro {@code TIER_1}, và cho phép trạm gần bãi giữ xe máy
 *   P&amp;R.</li>
 *   <li>{@link HanoiAccessEgressCostInjector}: quy đổi VoT phí gửi xe máy 5.000đ và bảo toàn
 *   phương án đi bộ {@code 0đ} tại cùng {@code stopIndex} trong {@code AccessPaths}.</li>
 *   <li>{@link StreetRequest#ofModes}: khởi tạo chính xác Multi-Mode Union
 *   ({@code WALK + MOTORBIKE_TO_PARK}) và tắt/bật Hub Pruning.</li>
 * </ul>
 */
class HanoiPhase3MultimodalRoutingTest extends GraphRoutingTest {

  private static final WgsCoordinate ORIGIN = new WgsCoordinate(21.0050, 105.8150);

  private StreetVertex originVertex;
  private final List<TransitStopVertex> localTier3Stops = new ArrayList<>();
  private TransitStopVertex metroTier1Stop;
  private LinkingContextFactory linkingContextFactory;

  @BeforeEach
  void setUpGraph() {
    modelOf(
      new GraphRoutingTest.Builder() {
        @Override
        public void build() {
          originVertex = intersection("Origin", ORIGIN);
          StreetVertex prev = originVertex;

          // Dựng hành lang dài 1.500m gồm 10 đoạn 150m:
          // - Tại N1 (150m): đặt 1 bãi giữ xe máy P&R (MOTORBIKE_TAG) để gửi xe xong tiếp tục đi.
          // - Từ N2..N9 (8 cột buýt TIER_3 dọc đường).
          // - Tại N10 (1.500m): 1 Ga Metro TIER_1 (MetroCatLinh).
          for (int i = 1; i <= 10; i++) {
            StreetVertex next = intersection("N" + i, ORIGIN.moveEastMeters(i * 150.0));
            biStreet(prev, next, 150);

            if (i == 1) {
              var motorbikeParking = VehicleParking.of()
                .id(new FeedScopedId("hn", "pr_motorbike_n1"))
                .name(new NonLocalizedString("Bai xe may N1"))
                .coordinate(next.toWgsCoordinate())
                .tags(List.of(VehicleParking.MOTORBIKE_TAG))
                .motorbikePlaces(true)
                .motorbikeFeeVnd(5_000)
                .bicyclePlaces(false)
                .carPlaces(false)
                .entrances(List.of(vehicleParkingEntrance(next, "pr_mb_e1", false, true)))
                .build();
              var helper = new VehicleParkingHelper(graph());
              var vertices = helper.createVehicleParkingVertices(motorbikeParking);
              VehicleParkingHelper.linkVehicleParkingEntrances(vertices);
              vertices.forEach(v -> biLink(v.getParkingEntrance().getVertex(), v));
            } else if (i == 10) {
              metroTier1Stop = stop("MetroCatLinh", next.toWgsCoordinate());
              biLink(next, metroTier1Stop);
            } else {
              TransitStopVertex busStop = stop("BusT3_" + i, next.toWgsCoordinate());
              biLink(next, busStop);
              localTier3Stops.add(busStop);
            }
            prev = next;
          }

          var vertexLinker = VertexLinkerTestFactory.of(graph());
          linkingContextFactory = new LinkingContextFactory(
            graph(),
            new VertexCreationService(vertexLinker)
          );
        }
      }
    );
  }

  @Test
  void hubStopPruningCutsTier3StopsAndBypassesMaxCountEarlyTermination() {
    Map<FeedScopedId, StopHierarchyTier> tierMap = new HashMap<>();
    for (TransitStopVertex s : localTier3Stops) {
      tierMap.put(s.getId(), StopHierarchyTier.TIER_3_LOCAL_BUS);
    }
    tierMap.put(metroTier1Stop.getId(), StopHierarchyTier.TIER_1_MASS_TRANSIT_HUB);

    var index = new StopHierarchyIndex(tierMap, Set.of(), true);
    var filterStrategy = new HanoiStopFilterStrategy(StreetMode.MOTORBIKE_TO_PARK, index);

    // Đặt maxStopCount = 5 (< 8 trạm TIER_3 dọc đường):
    // - Không bật Hub Pruning (P3a): Dijkstra dừng ở trạm TIER_3 thứ 5 -> MẤT Ga Metro TIER_1!
    // - Bật Hub Pruning (P3b): MaxCountTerminationStrategy bỏ qua TIER_3 -> tới đúng Ga Metro!
    var noPruneFinder = StreetNearbyStopFinder.of(linkingContextFactory).build();
    var p3aStops = noPruneFinder.findNearbyStops(
      originVertex,
      RouteRequest.defaultValue(),
      StreetMode.MOTORBIKE_TO_PARK,
      false,
      Duration.ofMinutes(35),
      5
    );
    assertEquals(5, p3aStops.size());
    assertFalse(
      p3aStops.stream().anyMatch(ns -> ns.stopId.equals(metroTier1Stop.getId())),
      "P3a không có Hub Pruning bị 5 trạm TIER_3 chặn đứng trước khi tới Ga Metro"
    );

    var prunedFinder = StreetNearbyStopFinder.of(linkingContextFactory)
      .withStopFilterStrategy(filterStrategy)
      .build();
    var p3bStops = prunedFinder.findNearbyStops(
      originVertex,
      RouteRequest.defaultValue(),
      StreetMode.MOTORBIKE_TO_PARK,
      false,
      Duration.ofMinutes(35),
      5
    );

    assertEquals(1, p3bStops.size());
    assertEquals(metroTier1Stop.getId(), p3bStops.iterator().next().stopId);
  }

  @Test
  void motorbikeToParkAcceptsTier1AndStopsNearMotorbikeParkingOnly() {
    FeedScopedId tier1 = new FeedScopedId("hn", "metro_cat_linh");
    FeedScopedId tier2NearPr = new FeedScopedId("hn", "bus_near_pr");
    FeedScopedId tier2Far = new FeedScopedId("hn", "bus_trunk_far");
    FeedScopedId tier3Local = new FeedScopedId("hn", "bus_local");

    var index = new StopHierarchyIndex(
      Map.of(
        tier1,
        StopHierarchyTier.TIER_1_MASS_TRANSIT_HUB,
        tier2NearPr,
        StopHierarchyTier.TIER_2_TRUNK_OR_PARKING,
        tier2Far,
        StopHierarchyTier.TIER_2_TRUNK_OR_PARKING,
        tier3Local,
        StopHierarchyTier.TIER_3_LOCAL_BUS
      ),
      Set.of(tier2NearPr),
      true
    );
    var strategy = new HanoiStopFilterStrategy(StreetMode.MOTORBIKE_TO_PARK, index);

    // State chưa gửi xe máy (arriveBy=false, vehicleParked=false) phải bị từ chối ở mọi tầng.
    State unparkedState = buildTraversedState(StreetMode.MOTORBIKE_TO_PARK, 500.0);
    assertFalse(unparkedState.isVehicleParked());
    assertFalse(
      strategy.countsTowardTermination(
        TransitStopVertex.of().withId(tier1).withCoordinate(ORIGIN).build(),
        unparkedState
      )
    );

    // State đã gửi xe máy qua bãi riêng (motorbikePlaces=true, bicyclePlaces=false):
    // chấp nhận Tier 1 và trạm gần bãi xe máy (250m), từ chối Tier 2 xa bãi xe máy và Tier 3.
    State parkedState = buildParkedMotorbikeState(5_000);
    assertTrue(parkedState.isVehicleParked());
    assertTrue(
      strategy.countsTowardTermination(
        TransitStopVertex.of().withId(tier1).withCoordinate(ORIGIN).build(),
        parkedState
      )
    );
    assertTrue(
      strategy.countsTowardTermination(
        TransitStopVertex.of().withId(tier2NearPr).withCoordinate(ORIGIN).build(),
        parkedState
      )
    );
    assertFalse(
      strategy.countsTowardTermination(
        TransitStopVertex.of().withId(tier2Far).withCoordinate(ORIGIN).build(),
        parkedState
      )
    );
    assertFalse(
      strategy.countsTowardTermination(
        TransitStopVertex.of().withId(tier3Local).withCoordinate(ORIGIN).build(),
        parkedState
      )
    );
  }

  @Test
  void paretoRound0PreservesZeroCostWalkAlongsideFasterPaidModes() {
    int catLinhStopIndex = 42;
    State walkState = buildTraversedState(StreetMode.WALK, 1170.0);
    State bikeState = buildTraversedState(StreetMode.MOTORBIKE_TO_PARK, 1500.0);

    RoutingAccessEgress walkAccess = new DefaultAccessEgress(catLinhStopIndex, walkState);
    RoutingAccessEgress motorbikeAccess = new DefaultAccessEgress(catLinhStopIndex, bikeState);

    var injector = new HanoiAccessEgressCostInjector(35.0);
    var minWalkByStop = HanoiAccessEgressCostInjector.indexMinWalkCostByStop(List.of(walkAccess));
    var injectedMotorbike = injector.applyModePenaltyAndVot(
      StreetMode.MOTORBIKE_TO_PARK,
      List.of(motorbikeAccess),
      TimeAndCostPenalty.ZERO,
      minWalkByStop
    );

    // Sau Pareto Guard, c1(MOTORBIKE_TO_PARK) > c1(WALK), còn duration(MOTORBIKE) < duration(WALK).
    assertTrue(injectedMotorbike.get(0).c1() > walkAccess.c1());
    assertTrue(injectedMotorbike.get(0).durationInSeconds() < walkAccess.durationInSeconds());

    // Đưa cả hai vào AccessPaths.create(..., MULTI_CRITERIA, ...) -> CẢ HAI phải sống sót!
    AccessPaths mcAccessPaths = AccessPaths.create(
      60,
      List.<RaptorAccessEgress>of(walkAccess, injectedMotorbike.get(0)),
      RaptorProfile.MULTI_CRITERIA,
      SearchDirection.FORWARD
    );
    assertEquals(2, mcAccessPaths.arrivedOnStreetByNumOfRides(0).size());

    // Kiểm chứng tách chi phí tiền mặt VND khỏi VehicleParkingEdge:
    // HanoiAccessEgressCostInjector đọc đúng motorbikeFeeVnd từ bãi đỗ đã đi qua (0đ vs 10.000đ).
    RoutingAccessEgress freeParked = new DefaultAccessEgress(
      99,
      buildParkedMotorbikeState(0)
    );
    RoutingAccessEgress paid10kParked = new DefaultAccessEgress(
      99,
      buildParkedMotorbikeState(10_000)
    );
    var freeInjected = injector.applyModePenaltyAndVot(
      StreetMode.MOTORBIKE_TO_PARK,
      List.of(freeParked),
      TimeAndCostPenalty.ZERO,
      Map.of()
    );
    var paid10kInjected = injector.applyModePenaltyAndVot(
      StreetMode.MOTORBIKE_TO_PARK,
      List.of(paid10kParked),
      TimeAndCostPenalty.ZERO,
      Map.of()
    );
    assertEquals(freeParked.c1(), freeInjected.get(0).c1());
    // 10.000đ * 35s/1000đ = 350s = 35.000 centi-seconds cộng trực tiếp, không trừ ngầm 175s.
    assertEquals(paid10kParked.c1() + 35_000, paid10kInjected.get(0).c1());
  }

  @Test
  void streetRequestOfModesSupportsMultiModeAndHubPruningToggle() {
    var union = StreetRequest.ofModes(List.of(StreetMode.WALK, StreetMode.MOTORBIKE_TO_PARK));
    assertTrue(union.isMultiMode());
    assertTrue(union.isHubPruningEnabled());
    assertEquals(2, union.modes().size());

    var p3aNoPrune = union.withHubPruning(false);
    assertFalse(p3aNoPrune.isHubPruningEnabled());
    assertTrue(p3aNoPrune.isMultiMode());

    var norm = new NonLocalizedString("Ga Cầu Giấy (BRT)");
    assertTrue(StopHierarchyIndex.normalizeVietnamese(norm.toString()).contains("cau giay"));
  }

  /**
   * [Hanoi Phase 3] Xác nhận Place.forVehicleParkingEntrance không ném NPE với MOTORBIKE_TO_PARK
   * và đọc đúng availability xe máy thay vì null.
   */
  @Test
  void placeForMotorbikeParkingEntranceUsesMotorbikeRealtimeAvailability() {
    var lotWithAvailability = VehicleParking.of()
      .id(new FeedScopedId("hn", "pr_rt_mb"))
      .name(new NonLocalizedString("Bai xe may realtime"))
      .coordinate(ORIGIN)
      .motorbikePlaces(true)
      .bicyclePlaces(false)
      .carPlaces(false)
      .availability(VehicleParkingSpaces.of().motorbikeSpaces(25).build())
      .entrance(b ->
        b
          .entranceId(new FeedScopedId("hn", "pr_rt_mb_e"))
          .name(new NonLocalizedString("Cong vao"))
          .coordinate(ORIGIN)
          .walkAccessible(true)
      )
      .build();
    var entranceVertex = new VehicleParkingEntranceVertex(
      lotWithAvailability.getEntrances().getFirst()
    );
    var req = StreetSearchRequest.of().withMode(StreetMode.MOTORBIKE_TO_PARK).build();
    State state = State.getInitialStates(Set.of(entranceVertex), req).iterator().next();

    Place place = Place.forVehicleParkingEntrance(entranceVertex, state);
    assertEquals(VertexType.VEHICLEPARKING, place.vertexType);
    assertTrue(place.vehicleParkingWithEntrance.isRealtime());
    // [Hanoi Phase 3] Xác nhận giới hạn chặng đầu xe máy gửi bãi mặc định là 15 phút
    assertEquals(
      Duration.ofMinutes(15),
      AccessEgressPreferences.DEFAULT.maxDuration().valueOf(StreetMode.MOTORBIKE_TO_PARK)
    );
  }

  private static State buildParkedMotorbikeState(int feeVnd) {
    var motorbikeLot = VehicleParking.of()
      .id(new FeedScopedId("hn", "pr_mb_test_" + feeVnd))
      .name(new NonLocalizedString("Bai xe may test"))
      .coordinate(ORIGIN)
      .tags(List.of(VehicleParking.MOTORBIKE_TAG))
      .motorbikePlaces(true)
      .motorbikeFeeVnd(feeVnd)
      .bicyclePlaces(false)
      .carPlaces(false)
      .entrance(b ->
        b
          .entranceId(new FeedScopedId("hn", "pr_mb_test_e_" + feeVnd))
          .name(new NonLocalizedString("Cong bai"))
          .coordinate(ORIGIN)
          .walkAccessible(true)
      )
      .build();
    var entranceVertex = new VehicleParkingEntranceVertex(motorbikeLot.getEntrances().get(0));
    var parkingEdge = VehicleParkingEdge.createVehicleParkingEdge(entranceVertex);
    var req = StreetSearchRequest.of().withMode(StreetMode.MOTORBIKE_TO_PARK).build();
    State init = State.getInitialStates(Set.of(entranceVertex), req).iterator().next();
    return parkingEdge.traverse(init)[0];
  }

  private static State buildTraversedState(StreetMode mode, double meters) {
    var gf = new GeometryFactory();
    var v1 = new SplitterVertex("s1_" + mode, 105.815, 21.005, new NonLocalizedString("s1"));
    var v2 = new SplitterVertex("s2_" + mode, 105.830, 21.005, new NonLocalizedString("s2"));
    var edge = new StreetEdgeBuilder<>()
      .withFromVertex(v1)
      .withToVertex(v2)
      .withGeometry(
        gf.createLineString(
          new Coordinate[] { new Coordinate(105.815, 21.005), new Coordinate(105.830, 21.005) }
        )
      )
      .withName("Truc HN")
      .withMeterLength(meters)
      .withPermission(StreetTraversalPermission.ALL)
      .withCarSpeed(7.8f)
      .buildAndConnect();
    var req = StreetSearchRequest.of().withMode(mode).build();
    State init = State.getInitialStates(Set.of(v1), req).iterator().next();
    return edge.traverse(init)[0];
  }
}
