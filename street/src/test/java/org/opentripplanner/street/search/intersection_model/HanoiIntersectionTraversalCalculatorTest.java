package org.opentripplanner.street.search.intersection_model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.street.model.StreetModelFactory.intersectionVertex;
import static org.opentripplanner.street.model.StreetModelFactory.streetEdgeBuilder;
import static org.opentripplanner.street.model.StreetTraversalPermission.ALL;
import static org.opentripplanner.street.model.StreetTraversalPermission.PEDESTRIAN;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.edge.StreetEdgeBuilder;
import org.opentripplanner.street.model.vertex.IntersectionVertex;
import org.opentripplanner.street.model.vertex.LabelledIntersectionVertex;
import org.opentripplanner.street.model.vertex.StreetVertex;
import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.street.search.request.StreetSearchRequest;
import org.opentripplanner.street.search.state.State;

/**
 * [Hanoi Phase 1] Bộ test JUnit 5 kiểm chứng mô hình nút giao {@link HanoiIntersectionTraversalCalculator}
 * và cơ chế giảm phạt cầu thang cầu vượt bộ hành / nhà ga trên {@link StreetEdge}.
 */
public class HanoiIntersectionTraversalCalculatorTest {

  private HanoiIntersectionTraversalCalculator calculator;

  @BeforeEach
  void setUp() {
    calculator = new HanoiIntersectionTraversalCalculator(DrivingDirection.RIGHT);
  }

  /** Kiểm tra Factory trả về đúng HanoiIntersectionTraversalCalculator và không bằng Simple. */
  @Test
  void factoryCreatesHanoiCalculator() {
    var created = IntersectionTraversalCalculator.create(
      IntersectionTraversalModel.HANOI,
      DrivingDirection.RIGHT
    );
    assertInstanceOf(HanoiIntersectionTraversalCalculator.class, created);
    assertNotEquals(new SimpleIntersectionTraversalCalculator(DrivingDirection.RIGHT), created);
    assertEquals(calculator, created);
  }

  /** Kiểm tra phạt nặng đi bộ băng thẳng qua đường primary (+165s) và trunk (+210s) không đèn. */
  @Test
  void penalizesUnprotectedDirectCrossingAcrossPrimaryAndTrunkArterials() {
    // East-west arterial passing through vertex v_mid (non-free-flowing)
    IntersectionVertex west = vertex("west", new Coordinate(0.0, 1.0), false, false);
    IntersectionVertex mid = vertex("mid", new Coordinate(1.0, 1.0), false, false);
    IntersectionVertex east = vertex("east", new Coordinate(2.0, 1.0), false, false);
    IntersectionVertex south = vertex("south", new Coordinate(1.0, 0.0), false, false);
    IntersectionVertex north = vertex("north", new Coordinate(1.0, 2.0), false, false);

    // Primary road 7.8 m/s
    edge(west, mid, 10.0, ALL, 7.8f);
    edge(mid, east, 10.0, ALL, 7.8f);

    // Pedestrian lanes from south -> mid -> north crossing the primary road directly
    StreetEdge approach = edge(south, mid, 1.0, PEDESTRIAN, 1.0f);
    StreetEdge depart = edge(mid, north, 1.0, PEDESTRIAN, 1.0f);

    double primaryDuration = calculator.computeTraversalDuration(
      mid,
      approach,
      depart,
      TraverseMode.WALK,
      1.3f,
      1.3f
    );
    assertTrue(
      primaryDuration >= HanoiIntersectionTraversalCalculator.DIRECT_CROSSING_PRIMARY_PENALTY_SEC,
      "Expected primary direct crossing penalty >= 165s, got " + primaryDuration
    );

    // Upgrade arterial to trunk speed (11.1 m/s)
    IntersectionVertex trunkMid = vertex("trunk_mid", new Coordinate(10.0, 1.0), false, false);
    edge(vertex("tw", new Coordinate(9.0, 1.0), false, false), trunkMid, 10.0, ALL, 11.1f);
    edge(trunkMid, vertex("te", new Coordinate(11.0, 1.0), false, false), 10.0, ALL, 11.1f);
    StreetEdge trunkApproach = edge(
      vertex("ts", new Coordinate(10.0, 0.0), false, false),
      trunkMid,
      1.0,
      PEDESTRIAN,
      1.0f
    );
    StreetEdge trunkDepart = edge(
      trunkMid,
      vertex("tn", new Coordinate(10.0, 2.0), false, false),
      1.0,
      PEDESTRIAN,
      1.0f
    );

    double trunkDuration = calculator.computeTraversalDuration(
      trunkMid,
      trunkApproach,
      trunkDepart,
      TraverseMode.WALK,
      1.3f,
      1.3f
    );
    assertTrue(
      trunkDuration >= HanoiIntersectionTraversalCalculator.DIRECT_CROSSING_TRUNK_PENALTY_SEC,
      "Expected trunk direct crossing penalty >= 210s, got " + trunkDuration
    );
  }

  /** Kiểm tra KHÔNG phạt nguy hiểm nếu có đèn đi bộ, vạch crossing hoặc cầu vượt bộ hành. */
  @Test
  void doesNotAddDangerPenaltyAtWalkingTrafficLightOrCrossingOrFootbridge() {
    IntersectionVertex west = vertex("west", new Coordinate(0.0, 1.0), false, false);
    IntersectionVertex east = vertex("east", new Coordinate(2.0, 1.0), false, false);
    IntersectionVertex south = vertex("south", new Coordinate(1.0, 0.0), false, false);
    IntersectionVertex north = vertex("north", new Coordinate(1.0, 2.0), false, false);

    // 1. Vertex with walking traffic light -> only ~15s light delay
    IntersectionVertex litMid = vertex("lit_mid", new Coordinate(1.0, 1.0), false, true);
    edge(west, litMid, 10.0, ALL, 11.1f);
    edge(litMid, east, 10.0, ALL, 11.1f);
    StreetEdge litFrom = edge(south, litMid, 1.0, PEDESTRIAN, 1.0f);
    StreetEdge litTo = edge(litMid, north, 1.0, PEDESTRIAN, 1.0f);

    double litDuration = calculator.computeTraversalDuration(
      litMid,
      litFrom,
      litTo,
      TraverseMode.WALK,
      1.3f,
      1.3f
    );
    assertEquals(15.0, litDuration, 1.0);

    // 2. Unlit vertex with marked crossing edge
    IntersectionVertex crossMid = vertex("cross_mid", new Coordinate(5.0, 1.0), false, false);
    edge(vertex("cw", new Coordinate(4.0, 1.0), false, false), crossMid, 10.0, ALL, 11.1f);
    edge(crossMid, vertex("ce", new Coordinate(6.0, 1.0), false, false), 10.0, ALL, 11.1f);
    StreetEdge crossFrom = edge(
      vertex("cs", new Coordinate(5.0, 0.0), false, false),
      crossMid,
      1.0,
      PEDESTRIAN,
      1.0f
    );
    StreetEdge crossTo = edgeBuilder(
      crossMid,
      vertex("cn", new Coordinate(5.0, 2.0), false, false),
      1.0,
      PEDESTRIAN,
      1.0f
    )
      .withCrossing(true)
      .buildAndConnect();

    double crossDuration = calculator.computeTraversalDuration(
      crossMid,
      crossFrom,
      crossTo,
      TraverseMode.WALK,
      1.3f,
      1.3f
    );
    assertTrue(crossDuration < 1.0, "Marked crossing should have no penalty, got " + crossDuration);

    // 3. Unlit vertex leading onto footbridge stairs
    IntersectionVertex bridgeMid = vertex("bridge_mid", new Coordinate(9.0, 1.0), false, false);
    edge(vertex("bw", new Coordinate(8.0, 1.0), false, false), bridgeMid, 10.0, ALL, 11.1f);
    edge(bridgeMid, vertex("be", new Coordinate(10.0, 1.0), false, false), 10.0, ALL, 11.1f);
    StreetEdge bridgeFrom = edge(
      vertex("bs", new Coordinate(9.0, 0.0), false, false),
      bridgeMid,
      1.0,
      PEDESTRIAN,
      1.0f
    );
    StreetEdge bridgeTo = edgeBuilder(
      bridgeMid,
      vertex("bn", new Coordinate(9.0, 2.0), false, false),
      1.0,
      PEDESTRIAN,
      1.0f
    )
      .withStairs(true)
      .withTransitOrFootbridgeStairs(true)
      .buildAndConnect();

    double bridgeDuration = calculator.computeTraversalDuration(
      bridgeMid,
      bridgeFrom,
      bridgeTo,
      TraverseMode.WALK,
      1.3f,
      1.3f
    );
    assertTrue(
      bridgeDuration < 1.0,
      "Footbridge stairs should have no crossing penalty, got " + bridgeDuration
    );
  }

  /** Kiểm tra chống phạt nhầm: đi thẳng dọc vỉa hè đại lộ qua ngã ba ngõ nhỏ không bị phạt. */
  @Test
  void doesNotPenalizeWalkingStraightAlongArterialSidewalkPastSideAlley() {
    IntersectionVertex west = vertex("west", new Coordinate(0.0, 1.0), false, false);
    IntersectionVertex mid = vertex("mid", new Coordinate(1.0, 1.0), false, false);
    IntersectionVertex east = vertex("east", new Coordinate(2.0, 1.0), false, false);
    IntersectionVertex alleyEnd = vertex("alley", new Coordinate(1.0, 0.0), false, false);

    StreetEdge arterialIn = edge(west, mid, 20.0, ALL, 7.8f);
    StreetEdge arterialOut = edge(mid, east, 20.0, ALL, 7.8f);
    // Side alley joining at mid (prevents vertex from being free-flowing)
    edge(mid, alleyEnd, 15.0, PEDESTRIAN, 1.0f);

    double straightAlongArterial = calculator.computeTraversalDuration(
      mid,
      arterialIn,
      arterialOut,
      TraverseMode.WALK,
      1.3f,
      1.3f
    );
    assertTrue(
      straightAlongArterial < 1.0,
      "Walking straight along arterial sidewalk must not be penalized, got " + straightAlongArterial
    );
  }

  /** Kiểm tra phân biệt rẽ phải cùng bên vỉa hè (không phạt) vs rẽ trái cắt ngang dòng xe (+110s). */
  @Test
  void differentiatesSafeRightTurnAndAcrossTrafficLeftTurnFromSideAlley() {
    IntersectionVertex west = vertex("west", new Coordinate(0.0, 1.0), false, false);
    IntersectionVertex mid = vertex("mid", new Coordinate(1.0, 1.0), false, false);
    IntersectionVertex east = vertex("east", new Coordinate(2.0, 1.0), false, false);
    IntersectionVertex south = vertex("south", new Coordinate(1.0, 0.0), false, false);

    // Side alley arriving from south heading north (angle = 0)
    StreetEdge alleyIn = edge(south, mid, 15.0, PEDESTRIAN, 1.0f);
    // Primary arterial: turning east is a right turn (safe sidewalk corner), turning west is a left turn across traffic
    StreetEdge primaryEast = edge(mid, east, 20.0, ALL, 7.8f);
    StreetEdge primaryWest = edge(mid, west, 20.0, ALL, 7.8f);

    double rightTurnDuration = calculator.computeTraversalDuration(
      mid,
      alleyIn,
      primaryEast,
      TraverseMode.WALK,
      1.3f,
      1.3f
    );
    assertTrue(
      rightTurnDuration < 5.0,
      "Right turn onto near-side sidewalk should not be penalized, got " + rightTurnDuration
    );

    double leftTurnAcrossTraffic = calculator.computeTraversalDuration(
      mid,
      alleyIn,
      primaryWest,
      TraverseMode.WALK,
      1.3f,
      1.3f
    );
    assertTrue(
      leftTurnAcrossTraffic >=
        HanoiIntersectionTraversalCalculator.ACROSS_TRAFFIC_PRIMARY_PENALTY_SEC,
      "Left turn across primary traffic should be penalized >= 110s, got " + leftTurnAcrossTraffic
    );
  }

  /** Kiểm tra bậc thang cầu vượt (bit 11) có thời gian & weight rẻ hơn bậc thang thường và rẻ hơn băng ngang đường. */
  @Test
  void footbridgeStairsHaveLowerWeightAndTimeThanRegularStairsAndBeatIllegalCrossing() {
    IntersectionVertex v1 = intersectionVertex("footbridge_bottom", 20.99, 105.80);
    IntersectionVertex v2 = intersectionVertex("footbridge_top", 20.9903, 105.80);

    StreetEdge regularStairs = streetEdgeBuilder(v1, v2, 35.0, PEDESTRIAN)
      .withStairs(true)
      .buildAndConnect();

    StreetEdge footbridgeStairs = streetEdgeBuilder(v1, v2, 35.0, PEDESTRIAN)
      .withStairs(true)
      .withTransitOrFootbridgeStairs(true)
      .buildAndConnect();

    StreetSearchRequest request = StreetSearchRequest.of()
      .withMode(StreetMode.WALK)
      .withWalk(w ->
        w.withSpeed(1.3).withReluctance(2.0).withStairsReluctance(1.65).withStairsTimeFactor(3.0)
      )
      .build();

    State regularAfter = regularStairs.traverse(new State(v1, request))[0];
    State footbridgeAfter = footbridgeStairs.traverse(new State(v1, request))[0];

    assertTrue(
      footbridgeAfter.getElapsedTimeSeconds() < regularAfter.getElapsedTimeSeconds(),
      "Footbridge stairs should traverse faster than regular stairs"
    );
    assertTrue(
      footbridgeAfter.getWeight() < regularAfter.getWeight(),
      "Footbridge stairs weight (" +
        footbridgeAfter.getWeight() +
        ") should be lower than regular stairs (" +
        regularAfter.getWeight() +
        ")"
    );

    // Footbridge total weight (2 flights ~70m + bridge deck) should remain below an unlit primary crossing penalty
    double footbridgeTwoFlightsWeight = footbridgeAfter.getWeight() * 2.0;
    double unlitPrimaryCrossingWeight =
      HanoiIntersectionTraversalCalculator.DIRECT_CROSSING_PRIMARY_PENALTY_SEC *
      request.walk().reluctance() *
      request.turnReluctance();
    assertTrue(
      footbridgeTwoFlightsWeight < unlitPrimaryCrossingWeight,
      "Footbridge (" +
        footbridgeTwoFlightsWeight +
        ") should be cheaper than unlit primary crossing (" +
        unlitPrimaryCrossingWeight +
        ")"
    );
  }

  /** Kiểm tra đi thẳng trên vỉa hè (footway -> footway) song song đại lộ không bị phạt băng đường. */
  @Test
  void doesNotPenalizeWalkingStraightOnFootwaySidewalkParallelToArterial() {
    IntersectionVertex mid = vertex("mid_sidewalk", new Coordinate(105.801, 20.990), false, false);
    IntersectionVertex west = vertex("west_sw", new Coordinate(105.800, 20.990), false, false);
    IntersectionVertex east = vertex("east_sw", new Coordinate(105.802, 20.990), false, false);
    IntersectionVertex south = vertex("south_sw", new Coordinate(105.801, 20.989), false, false);
    IntersectionVertex north = vertex("north_sw", new Coordinate(105.801, 20.991), false, false);

    // Parallel primary arterial sharing vertex `mid`
    edge(west, mid, 100.0, ALL, 8.5f);
    edge(mid, east, 100.0, ALL, 8.5f);

    // Parallel sidewalk footways (PEDESTRIAN only) sharing vertex `mid`
    StreetEdge footwayIn = edge(west, mid, 100.0, PEDESTRIAN, 0.0f);
    StreetEdge footwayOut = edge(mid, east, 100.0, PEDESTRIAN, 0.0f);

    // Transverse pedestrian path crossing E-W primary arterial at the same vertex
    StreetEdge crossIn = edge(south, mid, 100.0, PEDESTRIAN, 0.0f);
    StreetEdge crossOut = edge(mid, north, 100.0, PEDESTRIAN, 0.0f);

    double sidewalkDuration = calculator.computeTraversalDuration(
      mid,
      footwayIn,
      footwayOut,
      TraverseMode.WALK,
      1.3f,
      1.3f
    );
    assertTrue(
      sidewalkDuration < 1.0,
      "Straight footway sidewalk parallel to arterial should not be penalized, got " +
        sidewalkDuration
    );

    double transverseCrossingDuration = calculator.computeTraversalDuration(
      mid,
      crossIn,
      crossOut,
      TraverseMode.WALK,
      1.3f,
      1.3f
    );
    assertTrue(
      transverseCrossingDuration >=
        HanoiIntersectionTraversalCalculator.DIRECT_CROSSING_PRIMARY_PENALTY_SEC,
      "Perpendicular crossing across E-W primary at same vertex must still be penalized >= 165s, got " +
        transverseCrossingDuration
    );
  }

  private static IntersectionVertex vertex(
    String label,
    Coordinate coord,
    boolean hasHighwayLight,
    boolean hasCrossingLight
  ) {
    return new LabelledIntersectionVertex(
      label,
      coord.x,
      coord.y,
      hasHighwayLight,
      hasCrossingLight
    );
  }

  private static StreetEdge edge(
    StreetVertex from,
    StreetVertex to,
    double lengthMeters,
    StreetTraversalPermission permission,
    float carSpeed
  ) {
    return edgeBuilder(from, to, lengthMeters, permission, carSpeed).buildAndConnect();
  }

  private static StreetEdgeBuilder<?> edgeBuilder(
    StreetVertex from,
    StreetVertex to,
    double lengthMeters,
    StreetTraversalPermission permission,
    float carSpeed
  ) {
    LineString geom = GeometryUtils.getGeometryFactory().createLineString(new Coordinate[] {
      from.getCoordinate(),
      to.getCoordinate(),
    });
    return new StreetEdgeBuilder<>()
      .withFromVertex(from)
      .withToVertex(to)
      .withGeometry(geom)
      .withName(from.getLabel() + "_" + to.getLabel())
      .withMeterLength(lengthMeters)
      .withPermission(permission)
      .withCarSpeed(carSpeed);
  }
}
