package org.opentripplanner.graph_builder.module.osm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.core.model.i18n.I18NString;
import org.opentripplanner.graph_builder.module.osm.HanoiFootbridgeConnectivityHealer.GroundCandidate;
import org.opentripplanner.osm.model.OsmWay;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.edge.StreetEdgeBuilder;
import org.opentripplanner.street.model.vertex.LabelledIntersectionVertex;
import org.opentripplanner.street.model.vertex.SplitterVertex;
import org.opentripplanner.street.model.vertex.StreetVertex;
import org.opentripplanner.street.search.TraverseMode;

/**
 * [Hanoi Phase 1] Kiểm chứng lan truyền bit 11 sang cầu thang nối cầu vượt và hàn nối
 * các đầu cầu thang cụt trong bán kính {@code <= 6.0m} vào vỉa hè/đường đi bộ gần nhất.
 */
class HanoiFootbridgeConnectivityHealerTest {

  @Test
  void propagatesBit11ToUntaggedStepsTouchingFootbridgeOrChainedSteps() {
    OsmWay deck = OsmWay.of()
      .withId(100L)
      .withTag("highway", "footway")
      .withTag("bridge", "yes")
      .withTag("layer", "1")
      .addNodeRef(1L, 2L)
      .build();

    // Cầu thang chạm trực tiếp sàn cầu vượt nhưng không có tag bridge/layer.
    OsmWay stairTouchingDeck = OsmWay.of()
      .withId(101L)
      .withTag("highway", "steps")
      .withTag("incline", "up")
      .addNodeRef(3L, 1L)
      .build();

    // Nhánh cầu thang thứ 2 nối tiếp qua chiếu nghỉ với stairTouchingDeck.
    OsmWay chainedStairFlight = OsmWay.of()
      .withId(102L)
      .withTag("highway", "steps")
      .addNodeRef(4L, 3L)
      .build();

    // Cầu thang dốc dân sinh độc lập, không chạm cầu vượt / hầm / nhà ga.
    OsmWay standaloneResidentialStairs = OsmWay.of()
      .withId(200L)
      .withTag("highway", "steps")
      .addNodeRef(50L, 51L)
      .build();

    Set<Long> propagated = HanoiFootbridgeConnectivityHealer.findTransitOrFootbridgeStairWayIds(
      List.of(deck, stairTouchingDeck, chainedStairFlight, standaloneResidentialStairs)
    );

    assertTrue(propagated.contains(101L));
    assertTrue(propagated.contains(102L));
    assertFalse(propagated.contains(200L));
  }

  @Test
  void healsDanglingFootbridgeStairMidSegmentAndPrefersDedicatedSidewalk() {
    Graph graph = new Graph();

    // Sàn cầu vượt và đầu cụt của cầu thang cách vỉa hè ~1.1m (0.00001 độ vĩ tuyến)
    StreetVertex bridgeTop = addVertex(graph, "bridge_top", 105.8078, 20.99500);
    StreetVertex stairFootDangling = addVertex(graph, "stair_foot", 105.8076, 20.99486);
    connectBidirectional(
      bridgeTop,
      stairFootDangling,
      "footbridge stairs",
      StreetTraversalPermission.PEDESTRIAN,
      true,
      true
    );

    // Vỉa hè chuyên dụng chạy song song cách stairFootDangling ~1.1m
    StreetVertex swWest = addVertex(graph, "sw_west", 105.8074, 20.99485);
    StreetVertex swEast = addVertex(graph, "sw_east", 105.8078, 20.99485);
    List<GroundCandidate> candidates = new ArrayList<>();
    for (StreetEdge se : connectBidirectional(
      swWest,
      swEast,
      "sidewalk",
      StreetTraversalPermission.PEDESTRIAN,
      false,
      false
    )) {
      candidates.add(new GroundCandidate(se, true));
    }

    // Lòng đường cơ giới xa hơn (~4.4m)
    StreetVertex roadWest = addVertex(graph, "road_west", 105.8074, 20.99482);
    StreetVertex roadEast = addVertex(graph, "road_east", 105.8078, 20.99482);
    for (StreetEdge se : connectBidirectional(
      roadWest,
      roadEast,
      "Nguyen Trai",
      StreetTraversalPermission.ALL,
      false,
      false
    )) {
      candidates.add(new GroundCandidate(se, false));
    }

    int healed = HanoiFootbridgeConnectivityHealer.healDanglingFootbridgeStairs(
      graph,
      candidates,
      HanoiFootbridgeConnectivityHealer.DEFAULT_MAX_SNAP_DISTANCE_METERS
    );

    assertEquals(1, healed);
    // stairFootDangling đã nối vào SplitterVertex trên vỉa hè
    assertTrue(stairFootDangling.getOutgoing().size() >= 2);
    StreetEdge connectorOut = stairFootDangling
      .getOutgoing()
      .stream()
      .map(StreetEdge.class::cast)
      .filter(e -> !e.isStairs())
      .findFirst()
      .orElseThrow();
    assertTrue(connectorOut.getToVertex() instanceof SplitterVertex);
    assertEquals("sidewalk", connectorOut.getToVertex().getName().toString());
    assertTrue(connectorOut.canTraverse(TraverseMode.WALK));
    assertFalse(connectorOut.canTraverse(TraverseMode.CAR));
    assertFalse(connectorOut.canTraverse(TraverseMode.MOTORBIKE));
    assertTrue(connectorOut.isTransitOrFootbridgeStairs());
  }

  @Test
  void ignoresOutOfRangeAndConnectedAndNonFootbridgeStairs() {
    Graph graph = new Graph();

    // 1) Cầu thang cầu vượt cụt nhưng xa vỉa hè (> 6m, ~22m) -> bỏ qua
    StreetVertex fbTop = addVertex(graph, "fb_top", 105.8100, 20.99550);
    StreetVertex fbFarFoot = addVertex(graph, "fb_far_foot", 105.8100, 20.99520);
    connectBidirectional(
      fbTop,
      fbFarFoot,
      "far stairs",
      StreetTraversalPermission.PEDESTRIAN,
      true,
      true
    );

    // 2) Cầu thang cầu vượt đã nối kín cả 2 đầu -> bỏ qua
    StreetVertex fbConnectedFoot = addVertex(graph, "fb_conn_foot", 105.8102, 20.99502);
    connectBidirectional(
      fbTop,
      fbConnectedFoot,
      "connected stairs",
      StreetTraversalPermission.PEDESTRIAN,
      true,
      true
    );

    // 3) Cầu thang dân sinh cụt (bit 11 = false) gần đường (~1m) -> bỏ qua
    StreetVertex resTop = addVertex(graph, "res_top", 105.8105, 20.99510);
    StreetVertex resFoot = addVertex(graph, "res_foot", 105.8105, 20.99501);
    connectBidirectional(
      resTop,
      resFoot,
      "alley stairs",
      StreetTraversalPermission.PEDESTRIAN,
      true,
      false
    );

    StreetVertex groundW = addVertex(graph, "gw", 105.8099, 20.99500);
    StreetVertex groundE = addVertex(graph, "ge", 105.8108, 20.99500);
    List<GroundCandidate> candidates = new ArrayList<>();
    for (StreetEdge se : connectBidirectional(
      groundW,
      groundE,
      "ground walk",
      StreetTraversalPermission.PEDESTRIAN,
      false,
      false
    )) {
      candidates.add(new GroundCandidate(se, true));
    }
    // Nối fbConnectedFoot với groundE để degree >= 2
    connectBidirectional(
      fbConnectedFoot,
      groundE,
      "sidewalk link",
      StreetTraversalPermission.PEDESTRIAN,
      false,
      false
    );

    int healed = HanoiFootbridgeConnectivityHealer.healDanglingFootbridgeStairs(
      graph,
      candidates,
      HanoiFootbridgeConnectivityHealer.DEFAULT_MAX_SNAP_DISTANCE_METERS
    );

    assertEquals(0, healed);
  }

  private static StreetVertex addVertex(Graph graph, String label, double lon, double lat) {
    StreetVertex v = new LabelledIntersectionVertex(label, lon, lat, false, false);
    graph.addVertex(v);
    return v;
  }

  private static List<StreetEdge> connectBidirectional(
    StreetVertex a,
    StreetVertex b,
    String name,
    StreetTraversalPermission permission,
    boolean stairs,
    boolean transitOrFootbridgeStairs
  ) {
    Coordinate ca = a.getCoordinate();
    Coordinate cb = b.getCoordinate();
    LineString forwardGeom = GeometryUtils.makeLineString(ca, cb);
    LineString backwardGeom = forwardGeom.reverse();
    double meters = Math.max(1.0, GeometryUtils.sumDistances(forwardGeom));

    StreetEdge forward = new StreetEdgeBuilder<>()
      .withFromVertex(a)
      .withToVertex(b)
      .withGeometry(forwardGeom)
      .withName(I18NString.of(name))
      .withMeterLength(meters)
      .withPermission(permission)
      .withBack(false)
      .withStairs(stairs)
      .withTransitOrFootbridgeStairs(transitOrFootbridgeStairs)
      .withMotorbikeDisallowed(true)
      .buildAndConnect();

    StreetEdge backward = new StreetEdgeBuilder<>()
      .withFromVertex(b)
      .withToVertex(a)
      .withGeometry(backwardGeom)
      .withName(I18NString.of(name))
      .withMeterLength(meters)
      .withPermission(permission)
      .withBack(true)
      .withStairs(stairs)
      .withTransitOrFootbridgeStairs(transitOrFootbridgeStairs)
      .withMotorbikeDisallowed(true)
      .buildAndConnect();

    backward.shareData(forward);
    return List.of(forward, backward);
  }
}
