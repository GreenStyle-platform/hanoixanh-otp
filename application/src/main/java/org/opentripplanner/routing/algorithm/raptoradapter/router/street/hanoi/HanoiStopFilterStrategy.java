package org.opentripplanner.routing.algorithm.raptoradapter.router.street.hanoi;

import java.util.ArrayList;
import java.util.List;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.street.search.state.State;

/**
 * [Hanoi Phase 3] Chiến lược cắt tỉa trạm phân cấp ({@code Hierarchical Hub Stop Pruning})
 * dùng bên trong {@code NearbyStopFinderVisitor} và {@code StreetNearbyStopFinder}.
 * <p>
 * Khi mở bán kính {@code MOTORBIKE_TO_PARK}, chặn {@code MaxCountTerminationStrategy} đếm nhầm
 * các cột buýt địa phương {@code TIER_3} dọc đường khiến Dijkstra dừng sớm trước khi tới
 * Ga Metro hoặc Hub trung chuyển {@code TIER_1} / trạm gần bãi giữ xe máy.
 */
public class HanoiStopFilterStrategy {

  private final StreetMode mode;
  private final StopHierarchyIndex index;

  /** Danh sách trạm chính thức được thu nhận trực tiếp trong quá trình duyệt Dijkstra. */
  private final List<NearbyStop> primaryAccepted = new ArrayList<>();

  public HanoiStopFilterStrategy(StreetMode mode, StopHierarchyIndex index) {
    this.mode = mode;
    this.index = index;
  }

  /**
   * Kiểm tra một trạm đã đạt {@code state.isFinal()} có được phép tính vào bộ đếm dừng
   * {@code MaxCountTerminationStrategy} hay không. Trả {@code false} cho các trạm bị cắt tỉa
   * (như cột buýt {@code TIER_3} đối với {@code MOTORBIKE_TO_PARK}) để Dijkstra tiếp tục
   * mở rộng tới Hub.
   */
  public boolean countsTowardTermination(TransitStopVertex stopVertex, State state) {
    FeedScopedId stopId = stopVertex.getId();
    StopHierarchyTier tier = index.tierOf(stopId);
    return switch (mode) {
      case WALK -> true;
      case MOTORBIKE_TO_PARK -> isAcceptedForMotorbikePark(stopId, tier, state);
      default -> true;
    };
  }

  /**
   * Đánh giá và thu nhận một trạm ứng viên mà Dijkstra vừa duyệt tới.
   */
  public void considerStop(NearbyStop candidate, TransitStopVertex stopVertex) {
    FeedScopedId stopId = stopVertex.getId();
    StopHierarchyTier tier = index.tierOf(stopId);
    State state = candidate.state;

    if (mode == StreetMode.MOTORBIKE_TO_PARK) {
      if (isAcceptedForMotorbikePark(stopId, tier, state)) {
        primaryAccepted.add(candidate);
      }
    } else {
      primaryAccepted.add(candidate);
    }
  }

  /**
   * Chốt danh sách trạm hợp lệ cuối cùng sau khi Dijkstra kết thúc.
   */
  public List<NearbyStop> resolveAcceptedStops() {
    return List.copyOf(primaryAccepted);
  }

  private boolean isAcceptedForMotorbikePark(
    FeedScopedId stopId,
    StopHierarchyTier tier,
    State state
  ) {
    if (!state.getRequest().arriveBy() && !state.isVehicleParked()) {
      return false;
    }
    if (tier == StopHierarchyTier.TIER_1_MASS_TRANSIT_HUB) {
      return true;
    }
    return index.hasMotorbikeParkingLots() && index.isNearMotorbikeParking(stopId);
  }
}
