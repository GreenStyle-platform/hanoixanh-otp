package org.opentripplanner.osm.model;

import gnu.trove.TCollections;
import gnu.trove.list.TLongList;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.opentripplanner.osm.OsmProvider;

public class OsmWay extends OsmEntity {

  private static final Set<String> ESCALATOR_CONVEYING_TAGS = Set.of(
    "yes",
    "forward",
    "backward",
    "reversible"
  );

  private final TLongList nodes;

  OsmWay(long id, Map<String, String> tags, OsmProvider osmProvider, TLongList nodes) {
    super(id, tags, osmProvider);
    this.nodes = TCollections.unmodifiableList(nodes);
  }

  public static OsmWayBuilder of() {
    return new OsmWayBuilder();
  }

  public OsmWayBuilder copy() {
    return new OsmWayBuilder(this);
  }

  public TLongList getNodeRefs() {
    return nodes;
  }

  /**
   * Returns true if way geometry is a closed loop
   */
  public boolean isClosed() {
    int size = nodes.size();

    if (size > 2) {
      long a = nodes.get(0);
      long b = nodes.get(size - 1);
      return a == b;
    }
    return false;
  }

  /**
   * Returns true if way is both boarding location and closed polygon
   */
  public boolean isBoardingArea() {
    return isBoardingLocation() && isClosed();
  }

  /**
   * @return true if these are steps.
   */
  public boolean isSteps() {
    return isTag("highway", "steps");
  }

  /**
   * @return true if these are stairs.
   */
  public boolean isStairs() {
    return isTag("highway", "steps") && !isOneOfTags("conveying", ESCALATOR_CONVEYING_TAGS);
  }

  /**
   * [Hanoi Phase 1] Kiểm tra đoạn đường bậc thang ({@code highway=steps}, không phải thang cuốn)
   * có thuộc cầu vượt bộ hành, hầm đi bộ, nhà ga Metro hoặc nhà chờ công cộng hay không.
   * Thông tin này được lưu vào bit 11 của {@code StreetEdge.flags} lúc build graph để giảm
   * hệ số phạt leo cầu thang có điều kiện mà không tốn thêm bộ nhớ RAM.
   */
  public boolean isTransitOrFootbridgeStairs() {
    if (!isStairs()) {
      return false;
    }
    return (
      isTagTrue("bridge") ||
      isTag("bridge", "viaduct") ||
      isTagTrue("tunnel") ||
      isTagTrue("indoor") ||
      isTag("railway", "station") ||
      isTag("public_transport", "station") ||
      isTag("public_transport", "platform") ||
      (hasTag("layer") && !isTag("layer", "0"))
    );
  }

  /**
   * [Hanoi Phase 1] Kiểm tra way có phải hạ tầng cầu vượt bộ hành, hầm đi bộ hoặc nhà ga/sân ga
   * công cộng hay không, nhằm lan truyền bit 11 sang các đoạn {@code highway=steps} nối trực tiếp
   * (trên OSM Hà Nội, đa số cầu thang dẫn lên cầu vượt chỉ gắn {@code highway=steps} mà không lặp
   * lại tag {@code bridge=yes}/{@code layer=1}).
   */
  public boolean isTransitOrFootbridgeInfrastructure() {
    if (
      isTagTrue("tunnel") ||
      isTagTrue("indoor") ||
      isTag("railway", "station") ||
      isTag("public_transport", "station") ||
      isTag("public_transport", "platform")
    ) {
      return true;
    }
    boolean isBridge = isTagTrue("bridge") || isTag("bridge", "viaduct");
    return (
      isBridge &&
      (isTag("highway", "footway") ||
        isTag("highway", "path") ||
        isTag("highway", "pedestrian") ||
        isTag("highway", "steps"))
    );
  }

  /**
   * [Hanoi Phase 3] Xác định đoạn đường OSM có cấm xe máy 2 bánh có động cơ hay không
   * để nạp vào bit 12 ({@code MOTORBIKE_DISALLOWED_FLAG_INDEX}) của {@code StreetEdge}:
   * <ul>
   *   <li>Cho phép nếu có tag tường minh {@code motorcycle=yes|designated|permissive}.</li>
   *   <li>Cấm nếu có {@code motorcycle=no}, {@code motor_vehicle=no}, {@code vehicle=no},
   *   {@code motorroad=yes} (Vành đai 3 trên cao, Đại lộ Thăng Long làn chính),
   *   hoặc thuộc nhóm đường bộ hành/xe đạp/cao tốc/BRT ({@code motorway}, {@code busway},
   *   {@code footway}, {@code pedestrian}, {@code cycleway}, {@code steps}, {@code path}).</li>
   *   <li>Ngõ hẹp ({@code service=alley}, {@code living_street}) trả {@code false} để xe máy đi qua.</li>
   * </ul>
   */
  public boolean isMotorbikeDisallowed() {
    if (isTag("motorcycle", "no") || isTag("motor_vehicle", "no") || isTag("vehicle", "no")) {
      return true;
    }
    if (
      isTagTrue("motorcycle") ||
      isTag("motorcycle", "designated") ||
      isTag("motorcycle", "permissive")
    ) {
      return false;
    }
    if (isTagTrue("motorroad") || isSteps()) {
      return true;
    }
    String highway = getTag("highway");
    if (highway == null) {
      return false;
    }
    return switch (highway) {
      case
        "motorway",
        "motorway_link",
        "busway",
        "footway",
        "pedestrian",
        "cycleway",
        "steps",
        "corridor",
        "bridleway",
        "platform",
        "path" -> true;
      default -> false;
    };
  }

  /**
   * Checks the wheelchair-accessibility of this way. Stairs and escalators are by default
   * inaccessible but can be made accessible if they explicitly set wheelchair=true.
   */
  public boolean isWheelchairAccessible() {
    if (isSteps()) {
      return isTagTrue("wheelchair");
    } else {
      return super.isWheelchairAccessible();
    }
  }

  public boolean isEscalator() {
    return isTag("highway", "steps") && isOneOfTags("conveying", ESCALATOR_CONVEYING_TAGS);
  }

  public boolean isForwardEscalator() {
    return isEscalator() && isTag("conveying", "forward");
  }

  public boolean isBackwardEscalator() {
    return isEscalator() && isTag("conveying", "backward");
  }

  public boolean isInclineUp() {
    return isTag("incline", "up");
  }

  public boolean isInclineDown() {
    return isTag("incline", "down");
  }

  /**
   * Returns true if the way is considered an area.
   *
   * An area can be specified as such, or be one by default as an amenity.
   */
  public boolean isRoutableArea() {
    return (
      !isTag("area", "no") &&
      (isTag("area", "yes") ||
        isParking() ||
        isBikeParking() ||
        isBoardingArea() ||
        isIndoorRoutable()) &&
      getNodeRefs().size() > 2
    );
  }

  public boolean isBarrier() {
    return hasTag("barrier");
  }

  public boolean isFootway() {
    return isTag("highway", "footway");
  }

  public boolean isCrossing() {
    return isFootway() && isTag("footway", "crossing");
  }

  public boolean isServiceRoad() {
    return isTag("highway", "service");
  }

  /**
   * Whether a way is an entrance or an exit of a freeway/motorway or similar access-controlled, car-only road.
   */
  public boolean isMotorwayRamp() {
    return isTag("highway", "motorway_link");
  }

  public boolean isTurnLane() {
    Optional<TraverseDirection> oneWayCar = isOneWay("motorcar");
    boolean oneWay = oneWayCar.isPresent();
    return (
      !isNamed() &&
      oneWay &&
      (!isMotorwayRamp() || isTag("turn:lanes", "right") || isTag("turn:lanes", "left"))
    );
  }

  /** Whether this way is connected to the given way through their extremities. */
  public boolean isAdjacentTo(OsmWay way) {
    if (nodes.isEmpty() || way.nodes.isEmpty()) {
      return false;
    }

    long wayFirstNode = way.nodes.get(0);
    long wayLastNode = way.nodes.get(way.nodes.size() - 1);

    long firstNode = nodes.get(0);
    long lastNode = nodes.get(nodes.size() - 1);

    return (
      (firstNode == wayFirstNode && lastNode != wayLastNode) ||
      (firstNode == wayLastNode && lastNode != wayFirstNode) ||
      (lastNode == wayFirstNode && firstNode != wayLastNode) ||
      (lastNode == wayLastNode && firstNode != wayFirstNode)
    );
  }

  @Override
  public String url() {
    return String.format("https://www.openstreetmap.org/way/%d", getId());
  }

  /**
   * Returns true if this way is relevant for routing.
   *
   * @return if it is either a routable way, a P&R way or a boarding location.
   */
  public boolean isRelevantForRouting() {
    return isRoutable() || isParkAndRide() || isBikeParking() || isBoardingLocation();
  }
}
