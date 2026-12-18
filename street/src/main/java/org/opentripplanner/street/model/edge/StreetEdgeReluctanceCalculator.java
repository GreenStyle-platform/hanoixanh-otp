package org.opentripplanner.street.model.edge;

import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.street.search.request.StreetSearchRequest;
import org.opentripplanner.street.search.request.VehicleWalkingRequest;
import org.opentripplanner.street.search.request.WalkRequest;

class StreetEdgeReluctanceCalculator {

  /**
   * [Hanoi Phase 1] Trần hệ số ngại leo cầu thang áp dụng riêng cho cầu thang cầu vượt bộ hành
   * và nhà ga (giới hạn từ mặc định 1.65 xuống tối đa 1.1 để A* ưu tiên lối sang đường an toàn).
   */
  private static final double FOOTBRIDGE_STAIRS_MAX_RELUCTANCE = 1.1;

  /** Utility class, private constructor to prevent instantiation */
  private StreetEdgeReluctanceCalculator() {}

  /**
   * Compute reluctance for a regular street section. Note! This does not apply if in a wheelchair,
   * see {@link #computeWheelchairReluctance(StreetSearchRequest, double, boolean, boolean)}.
   */
  static double computeReluctance(
    StreetSearchRequest pref,
    TraverseMode traverseMode,
    boolean walkingBike,
    boolean edgeIsStairs
  ) {
    return computeReluctance(pref, traverseMode, walkingBike, edgeIsStairs, false);
  }

  /**
   * [Hanoi Phase 1] Phiên bản mở rộng nhận thêm {@code transitOrFootbridgeStairs} để phân tách
   * cầu thang hạ tầng sang đường/ga khỏi cầu thang dân sinh thông thường (giữ nguyên tương thích
   * ngược với hàm 4 tham số ở trên).
   */
  static double computeReluctance(
    StreetSearchRequest pref,
    TraverseMode traverseMode,
    boolean walkingBike,
    boolean edgeIsStairs,
    boolean transitOrFootbridgeStairs
  ) {
    return switch (traverseMode) {
      case WALK -> walkingBike
        ? computeBikeWalkingReluctance(pref.bike().walking(), edgeIsStairs)
        : computeWalkReluctance(pref.walk(), edgeIsStairs, transitOrFootbridgeStairs);
      case BICYCLE -> pref.bike().reluctance();
      case CAR -> pref.car().reluctance();
      case SCOOTER -> pref.scooter().reluctance();
      case MOTORBIKE -> pref.motorbike().reluctance();
      default -> throw new IllegalArgumentException(
        "getReluctance(): Invalid mode " + traverseMode
      );
    };
  }

  /**
   * [Hanoi Phase 1] Chỉ hạ {@code stairsReluctance} xuống tối đa {@code 1.1} khi người dùng
   * đi bộ qua cầu vượt / nhà ga; mọi cầu thang khác vẫn giữ nguyên hệ số phạt của request.
   */
  private static double computeWalkReluctance(
    WalkRequest req,
    boolean edgeIsStairs,
    boolean transitOrFootbridgeStairs
  ) {
    if (!edgeIsStairs) {
      return req.reluctance();
    }
    double stairsReluctance = transitOrFootbridgeStairs
      ? Math.min(req.stairsReluctance(), FOOTBRIDGE_STAIRS_MAX_RELUCTANCE)
      : req.stairsReluctance();
    return req.reluctance() * stairsReluctance;
  }

  private static double computeBikeWalkingReluctance(
    VehicleWalkingRequest pref,
    boolean edgeIsStairs
  ) {
    return pref.reluctance() * (edgeIsStairs ? pref.stairsReluctance() : 1);
  }

  static double computeWheelchairReluctance(
    StreetSearchRequest request,
    double maxSlope,
    boolean edgeWheelchairAccessible,
    boolean stairs
  ) {
    var wheelchair = request.wheelchair();
    // Add reluctance if street is not wheelchair accessible
    double reluctance = edgeWheelchairAccessible ? 1.0 : wheelchair.inaccessibleStreetReluctance();
    reluctance *= request.walk().reluctance();

    // Add reluctance for stairs
    if (stairs) {
      reluctance *= wheelchair.stairsReluctance();
    }

    // Add reluctance for exceeding the max slope
    double slopeExceededBy = Math.abs(maxSlope) - wheelchair.maxSlope();
    if (slopeExceededBy > 0.0) {
      double slopeExceededReluctance = wheelchair.slopeExceededReluctance();
      if (slopeExceededReluctance > 0.0) {
        // if we exceed the max slope the cost increases multiplied by how much you go over the maxSlope
        reluctance *= 1.0 + 100.0 * slopeExceededBy * slopeExceededReluctance;
      }
    }
    return reluctance;
  }
}
