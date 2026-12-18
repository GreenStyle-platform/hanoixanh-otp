package org.opentripplanner.graph_builder.module.osm;

import gnu.trove.iterator.TLongIterator;
import gnu.trove.set.hash.TLongHashSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.linearref.LinearLocation;
import org.locationtech.jts.linearref.LocationIndexedLine;
import org.opentripplanner.core.model.i18n.I18NString;
import org.opentripplanner.osm.model.OsmWay;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.geometry.SphericalDistanceLibrary;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.SplitStreetEdge;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.edge.StreetEdgeBuilder;
import org.opentripplanner.street.model.vertex.SplitterVertex;
import org.opentripplanner.street.model.vertex.StreetVertex;
import org.opentripplanner.street.model.vertex.Vertex;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * [Hanoi Phase 1] Chuẩn hóa liên thông và nhận diện cầu vượt bộ hành cho đồ thị Hà Nội:
 * <ol>
 *   <li>Lan truyền cờ bit 11 ({@code transitOrFootbridgeStairs}) theo topo OSM sang mọi đoạn
 *   {@code highway=steps} nối vào sàn cầu vượt, hầm đi bộ hoặc nhà ga (khắc phục việc đa số
 *   cầu thang cầu vượt ở Hà Nội chỉ gắn {@code highway=steps} mà không lặp lại tag
 *   {@code bridge=yes}/{@code layer=1}).</li>
 *   <li>Hàn nối các đầu chân cầu thang cầu vượt bị cụt ({@code degree = 1}) trong bán kính
 *   nhỏ ({@code <= 6.0 m}) vào vỉa hè / đường đi bộ mặt đất gần nhất, giúp cầu vượt bị hở topo
 *   như khu vực ĐH KHTN Nguyễn Trãi hoạt động thông suốt.</li>
 * </ol>
 */
final class HanoiFootbridgeConnectivityHealer {

  private static final Logger LOG = LoggerFactory.getLogger(
    HanoiFootbridgeConnectivityHealer.class
  );

  static final double DEFAULT_MAX_SNAP_DISTANCE_METERS = 6.0;

  private static final double GRID_CELL_DEGREES = 0.001;
  private static final double ENDPOINT_SNAP_TOLERANCE_METERS = 0.1;
  private static final double MIN_CONNECTOR_LENGTH_METERS = 0.5;
  private static final float FOOTBRIDGE_CONNECTOR_WALK_SAFETY = 0.85f;
  private static final int MAX_PROPAGATION_PASSES = 4;
  private static final GeometryFactory GEOMETRY_FACTORY = GeometryUtils.getGeometryFactory();

  private HanoiFootbridgeConnectivityHealer() {}

  /**
   * Ứng viên cạnh đi bộ mặt đất để hàn nối chân cầu thang cầu vượt bị cụt.
   */
  record GroundCandidate(StreetEdge edge, boolean dedicatedFootway) {}

  private record SnapCandidate(
    GroundCandidate candidate,
    Coordinate projection,
    double distanceMeters
  ) {}

  /**
   * Tìm toàn bộ OSM way IDs là bậc thang ({@code highway=steps}, không phải thang cuốn) thuộc
   * cầu vượt bộ hành, hầm đi bộ hoặc nhà ga dựa trên cả tag của chính way lẫn quan hệ chạm nút
   * với hạ tầng cầu vượt/hầm/nhà ga.
   */
  static Set<Long> findTransitOrFootbridgeStairWayIds(Collection<OsmWay> ways) {
    TLongHashSet infraNodes = new TLongHashSet();
    List<OsmWay> stairWays = new ArrayList<>();

    for (OsmWay way : ways) {
      if (way.isTransitOrFootbridgeInfrastructure()) {
        addAllNodes(infraNodes, way);
      }
      if (way.isStairs()) {
        stairWays.add(way);
      }
    }

    Set<Long> matchedWayIds = new HashSet<>();
    for (int pass = 0; pass < MAX_PROPAGATION_PASSES; pass++) {
      boolean changed = false;
      for (OsmWay stairWay : stairWays) {
        if (matchedWayIds.contains(stairWay.getId())) {
          continue;
        }
        if (stairWay.isTransitOrFootbridgeStairs() || touchesAnyNode(stairWay, infraNodes)) {
          matchedWayIds.add(stairWay.getId());
          addAllNodes(infraNodes, stairWay);
          changed = true;
        }
      }
      if (!changed) {
        break;
      }
    }

    if (!matchedWayIds.isEmpty()) {
      LOG.info(
        "[Hanoi Phase 1] Propagated transit/footbridge bit 11 to {} stair ways (out of {} total stair ways).",
        matchedWayIds.size(),
        stairWays.size()
      );
    }
    return matchedWayIds;
  }

  /**
   * Tìm các đầu cụt ({@code degree = 1}) của cầu thang cầu vượt/nhà ga và nối bằng cạnh đi bộ
   * hai chiều tới vỉa hè hoặc đường đi bộ mặt đất gần nhất trong phạm vi {@code maxSnapDistanceMeters}.
   *
   * @return số đầu cầu thang cụt đã được hàn nối.
   */
  static int healDanglingFootbridgeStairs(
    Graph graph,
    Collection<GroundCandidate> groundCandidates,
    double maxSnapDistanceMeters
  ) {
    if (groundCandidates.isEmpty()) {
      return 0;
    }

    List<StreetVertex> danglingEndpoints = findDanglingFootbridgeStairEndpoints(graph);
    if (danglingEndpoints.isEmpty()) {
      return 0;
    }

    Map<Long, List<GroundCandidate>> grid = new HashMap<>();
    Set<StreetEdge> removedEdges = new HashSet<>();
    for (GroundCandidate candidate : groundCandidates) {
      if (candidate.edge() != null && candidate.edge().getGeometry() != null) {
        insertIntoGrid(grid, candidate);
      }
    }

    int healedCount = 0;
    int splitCounter = 0;
    for (StreetVertex endpoint : danglingEndpoints) {
      SnapCandidate best = findBestGroundCandidate(
        endpoint,
        grid,
        removedEdges,
        maxSnapDistanceMeters
      );
      if (best == null) {
        continue;
      }

      StreetVertex targetVertex = resolveOrSplitTargetVertex(
        graph,
        best,
        grid,
        removedEdges,
        splitCounter++
      );
      if (targetVertex == null || targetVertex == endpoint) {
        continue;
      }

      connectPedestrianConnector(endpoint, targetVertex);
      healedCount++;
    }

    LOG.info(
      "[Hanoi Phase 1] Healed {} dangling footbridge/transit stair endpoints (out of {} detected within {}m).",
      healedCount,
      danglingEndpoints.size(),
      maxSnapDistanceMeters
    );
    return healedCount;
  }

  private static List<StreetVertex> findDanglingFootbridgeStairEndpoints(Graph graph) {
    List<StreetVertex> dangling = new ArrayList<>();
    for (StreetVertex vertex : graph.getVerticesOfType(StreetVertex.class)) {
      if (isDanglingFootbridgeStairEndpoint(vertex)) {
        dangling.add(vertex);
      }
    }
    return dangling;
  }

  private static boolean isDanglingFootbridgeStairEndpoint(StreetVertex vertex) {
    Collection<Edge> incoming = vertex.getIncoming();
    Collection<Edge> outgoing = vertex.getOutgoing();
    if (incoming.isEmpty() && outgoing.isEmpty()) {
      return false;
    }

    Set<Vertex> neighbors = new HashSet<>();
    for (Edge edge : incoming) {
      if (!isFootbridgeStairEdge(edge)) {
        return false;
      }
      if (edge.getFromVertex() != vertex) {
        neighbors.add(edge.getFromVertex());
      }
    }
    for (Edge edge : outgoing) {
      if (!isFootbridgeStairEdge(edge)) {
        return false;
      }
      if (edge.getToVertex() != vertex) {
        neighbors.add(edge.getToVertex());
      }
    }
    return neighbors.size() == 1;
  }

  private static boolean isFootbridgeStairEdge(Edge edge) {
    return (
      edge instanceof StreetEdge streetEdge &&
      streetEdge.isStairs() &&
      streetEdge.isTransitOrFootbridgeStairs()
    );
  }

  private static SnapCandidate findBestGroundCandidate(
    StreetVertex endpoint,
    Map<Long, List<GroundCandidate>> grid,
    Set<StreetEdge> removedEdges,
    double maxSnapDistanceMeters
  ) {
    double xScale = Math.cos(Math.toRadians(endpoint.getLat()));
    Coordinate targetCoord = new Coordinate(endpoint.getLon() * xScale, endpoint.getLat());
    int baseCellX = toCell(endpoint.getLon());
    int baseCellY = toCell(endpoint.getLat());

    Set<StreetEdge> visitedEdges = new HashSet<>();
    SnapCandidate bestFootway = null;
    SnapCandidate bestGeneral = null;

    for (int dx = -1; dx <= 1; dx++) {
      for (int dy = -1; dy <= 1; dy++) {
        List<GroundCandidate> bucket = grid.get(cellKey(baseCellX + dx, baseCellY + dy));
        if (bucket == null) {
          continue;
        }
        for (GroundCandidate candidate : bucket) {
          StreetEdge edge = candidate.edge();
          if (
            removedEdges.contains(edge) ||
            !visitedEdges.add(edge) ||
            edge.getFromVertex() == endpoint ||
            edge.getToVertex() == endpoint
          ) {
            continue;
          }

          Coordinate projection = projectOntoEdge(edge.getGeometry(), targetCoord, xScale);
          double distMeters = SphericalDistanceLibrary.distance(
            endpoint.getCoordinate(),
            projection
          );
          if (distMeters > maxSnapDistanceMeters) {
            continue;
          }

          if (candidate.dedicatedFootway()) {
            if (bestFootway == null || distMeters < bestFootway.distanceMeters()) {
              bestFootway = new SnapCandidate(candidate, projection, distMeters);
            }
          } else {
            if (bestGeneral == null || distMeters < bestGeneral.distanceMeters()) {
              bestGeneral = new SnapCandidate(candidate, projection, distMeters);
            }
          }
        }
      }
    }

    return bestFootway != null ? bestFootway : bestGeneral;
  }

  private static StreetVertex resolveOrSplitTargetVertex(
    Graph graph,
    SnapCandidate best,
    Map<Long, List<GroundCandidate>> grid,
    Set<StreetEdge> removedEdges,
    int splitIndex
  ) {
    StreetEdge bestEdge = best.candidate().edge();
    Coordinate projection = best.projection();

    if (
      SphericalDistanceLibrary.distance(projection, bestEdge.getFromVertex().getCoordinate()) <
        ENDPOINT_SNAP_TOLERANCE_METERS &&
      bestEdge.getFromVertex() instanceof StreetVertex fromStreetVertex
    ) {
      return fromStreetVertex;
    }
    if (
      SphericalDistanceLibrary.distance(projection, bestEdge.getToVertex().getCoordinate()) <
        ENDPOINT_SNAP_TOLERANCE_METERS &&
      bestEdge.getToVertex() instanceof StreetVertex toStreetVertex
    ) {
      return toStreetVertex;
    }

    StreetEdge reverseEdge = findReverseEdge(bestEdge);
    SplitterVertex splitVertex = new SplitterVertex(
      "hanoi_footbridge_snap_" + splitIndex,
      projection.x,
      projection.y,
      bestEdge.getName()
    );
    graph.addVertex(splitVertex);

    boolean dedicatedFootway = best.candidate().dedicatedFootway();
    splitAndUpdateGrid(graph, bestEdge, splitVertex, dedicatedFootway, grid, removedEdges);
    if (reverseEdge != null && !removedEdges.contains(reverseEdge)) {
      splitAndUpdateGrid(graph, reverseEdge, splitVertex, dedicatedFootway, grid, removedEdges);
    }

    return splitVertex;
  }

  private static void splitAndUpdateGrid(
    Graph graph,
    StreetEdge edge,
    SplitterVertex splitVertex,
    boolean dedicatedFootway,
    Map<Long, List<GroundCandidate>> grid,
    Set<StreetEdge> removedEdges
  ) {
    SplitStreetEdge split = edge.splitDestructively(splitVertex);
    graph.removeEdge(edge);
    removedEdges.add(edge);
    if (split.head() != null) {
      insertIntoGrid(grid, new GroundCandidate(split.head(), dedicatedFootway));
    }
    if (split.tail() != null) {
      insertIntoGrid(grid, new GroundCandidate(split.tail(), dedicatedFootway));
    }
  }

  private static StreetEdge findReverseEdge(StreetEdge edge) {
    LineString expectedReverse = edge.getGeometry().reverse();
    for (Edge outgoing : edge.getToVertex().getOutgoing()) {
      if (
        outgoing instanceof StreetEdge candidate &&
        candidate != edge &&
        candidate.getToVertex() == edge.getFromVertex() &&
        candidate.isBack() != edge.isBack() &&
        candidate.getGeometry() != null &&
        candidate.getGeometry().equalsExact(expectedReverse, 1e-7)
      ) {
        return candidate;
      }
    }
    return null;
  }

  private static void connectPedestrianConnector(StreetVertex stairEnd, StreetVertex groundTarget) {
    double distanceMeters = Math.max(
      MIN_CONNECTOR_LENGTH_METERS,
      SphericalDistanceLibrary.distance(stairEnd.getCoordinate(), groundTarget.getCoordinate())
    );
    LineString forwardGeom = GeometryUtils.makeLineString(
      stairEnd.getCoordinate(),
      groundTarget.getCoordinate()
    );
    LineString backwardGeom = forwardGeom.reverse();
    I18NString name = I18NString.of("footbridge connector");

    StreetEdge forward = new StreetEdgeBuilder<>()
      .withFromVertex(stairEnd)
      .withToVertex(groundTarget)
      .withGeometry(forwardGeom)
      .withName(name)
      .withBogusName(true)
      .withMeterLength(distanceMeters)
      .withPermission(StreetTraversalPermission.PEDESTRIAN)
      .withBack(false)
      .withStairs(false)
      .withTransitOrFootbridgeStairs(true)
      .withMotorbikeDisallowed(true)
      .withWheelchairAccessible(true)
      .withWalkSafetyFactor(FOOTBRIDGE_CONNECTOR_WALK_SAFETY)
      .buildAndConnect();

    StreetEdge backward = new StreetEdgeBuilder<>()
      .withFromVertex(groundTarget)
      .withToVertex(stairEnd)
      .withGeometry(backwardGeom)
      .withName(name)
      .withBogusName(true)
      .withMeterLength(distanceMeters)
      .withPermission(StreetTraversalPermission.PEDESTRIAN)
      .withBack(true)
      .withStairs(false)
      .withTransitOrFootbridgeStairs(true)
      .withMotorbikeDisallowed(true)
      .withWheelchairAccessible(true)
      .withWalkSafetyFactor(FOOTBRIDGE_CONNECTOR_WALK_SAFETY)
      .buildAndConnect();

    backward.shareData(forward);
  }

  private static Coordinate projectOntoEdge(
    LineString geom,
    Coordinate scaledTarget,
    double xScale
  ) {
    Coordinate[] coords = new Coordinate[geom.getNumPoints()];
    for (int i = 0; i < coords.length; i++) {
      Coordinate c = (Coordinate) geom.getCoordinateN(i).clone();
      c.x *= xScale;
      coords[i] = c;
    }
    LineString projectedLine = GEOMETRY_FACTORY.createLineString(coords);
    LinearLocation location = new LocationIndexedLine(projectedLine).project(scaledTarget);
    return location.getCoordinate(geom);
  }

  private static void insertIntoGrid(
    Map<Long, List<GroundCandidate>> grid,
    GroundCandidate candidate
  ) {
    Envelope env = candidate.edge().getGeometry().getEnvelopeInternal();
    int minX = toCell(env.getMinX());
    int maxX = toCell(env.getMaxX());
    int minY = toCell(env.getMinY());
    int maxY = toCell(env.getMaxY());
    for (int cx = minX; cx <= maxX; cx++) {
      for (int cy = minY; cy <= maxY; cy++) {
        grid.computeIfAbsent(cellKey(cx, cy), ignored -> new ArrayList<>()).add(candidate);
      }
    }
  }

  private static int toCell(double degrees) {
    return (int) Math.floor(degrees / GRID_CELL_DEGREES);
  }

  private static long cellKey(int cx, int cy) {
    return ((long) cx << 32) ^ (cy & 0xffffffffL);
  }

  private static void addAllNodes(TLongHashSet target, OsmWay way) {
    for (TLongIterator it = way.getNodeRefs().iterator(); it.hasNext(); ) {
      target.add(it.next());
    }
  }

  private static boolean touchesAnyNode(OsmWay way, TLongHashSet nodeIds) {
    for (TLongIterator it = way.getNodeRefs().iterator(); it.hasNext(); ) {
      if (nodeIds.contains(it.next())) {
        return true;
      }
    }
    return false;
  }
}
