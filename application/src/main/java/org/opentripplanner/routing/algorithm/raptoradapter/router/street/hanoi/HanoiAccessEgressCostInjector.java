package org.opentripplanner.routing.algorithm.raptoradapter.router.street.hanoi;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.framework.model.TimeAndCost;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.RoutingAccessEgress;
import org.opentripplanner.routing.api.request.framework.TimeAndCostPenalty;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.edge.VehicleParkingEdge;
import org.opentripplanner.street.search.state.State;

/**
 * [Hanoi Phase 3] Bộ tiêm chi phí tổng quát VoT (Value of Time) cho chặng đầu/cuối khi hợp nhất
 * đa phương thức ({@code Multi-Mode Access/Egress Union}) vào 1 lượt {@code McRangeRaptor}.
 * <p>
 * Mục tiêu kép:
 * <ol>
 *   <li>Quy đổi chi phí tiền mặt thực tế (phí gửi xe máy 5.000đ) sang đơn vị centi-seconds theo
 *   hệ số VoT để RAPTOR đánh giá công bằng giữa đi bộ miễn phí và gửi xe máy có phí.</li>
 *   <li><b>Bảo toàn Pareto vòng 0:</b> tại cùng một {@code stopIndex}, đảm bảo phương thức trả
 *   phí luôn có {@code c1()} lớn hơn phương án đi bộ {@code 0đ}, giúp cả hai trở thành
 *   <b>không thống trị nhau (non-dominated)</b> — một phương án <i>đến sớm hơn</i>, phương án
 *   kia <i>rẻ hơn</i>.</li>
 * </ol>
 */
public class HanoiAccessEgressCostInjector {

  /** Giá trị Thời gian mặc định (mức Cân bằng: 35 giây tương đương 1.000 VND). */
  public static final double DEFAULT_VOT_SECONDS_PER_1000_VND = 35.0;
  /** Phí gửi xe máy tiêu chuẩn mặc định tại bãi P&amp;R (5.000 VND) khi bãi không khai báo giá riêng. */
  public static final int MOTORBIKE_PARKING_FEE_VND = 5_000;
  /** Biên độ tối thiểu (100 centi-seconds = 1s) để tách biệt chi phí tổng quát so với đi bộ 0đ. */
  private static final int PARETO_TIE_BREAKER_CENTI_SEC = 100;

  private final double votSecondsPer1000Vnd;

  public HanoiAccessEgressCostInjector() {
    this(DEFAULT_VOT_SECONDS_PER_1000_VND);
  }

  public HanoiAccessEgressCostInjector(double votSecondsPer1000Vnd) {
    this.votSecondsPer1000Vnd = Math.max(1.0, votSecondsPer1000Vnd);
  }

  /**
   * Lập bảng {@code stopIndex -> c1 nhỏ nhất của đường đi bộ 0đ} làm mốc bảo vệ Pareto vòng 0.
   */
  public static Map<Integer, Integer> indexMinWalkCostByStop(
    List<RoutingAccessEgress> walkPaths
  ) {
    if (walkPaths.isEmpty()) {
      return Map.of();
    }
    Map<Integer, Integer> minByStop = new HashMap<>();
    for (RoutingAccessEgress ae : walkPaths) {
      minByStop.merge(ae.stop(), ae.c1(), Math::min);
    }
    return minByStop;
  }

  /**
   * Áp dụng đồng thời {@code configuredPenalty} (nếu có) và chi phí tiền tệ quy đổi VoT
   * cho từng {@link RoutingAccessEgress} thuộc {@code branchMode} trong 1 lần gọi {@code withPenalty}
   * duy nhất, bảo toàn phương án đi bộ {@code 0đ} tại các trạm trùng với {@code minWalkC1ByStop}.
   */
  public List<RoutingAccessEgress> applyModePenaltyAndVot(
    StreetMode branchMode,
    List<RoutingAccessEgress> paths,
    TimeAndCostPenalty configuredPenalty,
    Map<Integer, Integer> minWalkC1ByStop
  ) {
    if (paths.isEmpty()) {
      return paths;
    }

    List<RoutingAccessEgress> result = new ArrayList<>(paths.size());
    for (RoutingAccessEgress ae : paths) {
      TimeAndCost basePenalty = configuredPenalty.isEmpty()
        ? TimeAndCost.ZERO
        : configuredPenalty.calculate(ae.durationInSeconds());

      Cost votCost = computeAdditionalVotCost(branchMode, ae, configuredPenalty);
      int candidateC1 = ae.c1() + basePenalty.cost().toCentiSeconds() + votCost.toCentiSeconds();

      // [Hanoi Phase 3 - Bảo toàn Pareto vòng 0] Nếu tại cùng trạm có đường đi bộ 0đ,
      // bảo đảm phương thức có phí không bao giờ có c1() <= c1(WALK) để tránh bị xóa mất.
      if (branchMode != StreetMode.WALK && !ae.isWalkOnly()) {
        Integer walkC1 = minWalkC1ByStop.get(ae.stop());
        if (walkC1 != null && candidateC1 <= walkC1) {
          int deltaCentiSec = (walkC1 - candidateC1) + PARETO_TIE_BREAKER_CENTI_SEC;
          votCost = votCost.plus(Cost.costOfCentiSeconds(deltaCentiSec));
        }
      }

      Cost totalCost = basePenalty.cost().plus(votCost);
      TimeAndCost totalPenalty = new TimeAndCost(basePenalty.time(), totalCost);
      if (totalPenalty.isZero()) {
        result.add(ae);
      } else {
        result.add(ae.withPenalty(totalPenalty));
      }
    }
    return result;
  }

  private Cost computeAdditionalVotCost(
    StreetMode branchMode,
    RoutingAccessEgress ae,
    TimeAndCostPenalty configuredPenalty
  ) {
    if (ae.isWalkOnly() || !configuredPenalty.isEmpty()) {
      return Cost.ZERO;
    }
    double extraSeconds = switch (branchMode) {
      case MOTORBIKE_TO_PARK -> {
        int feeVnd = resolveMotorbikeParkingFeeVnd(ae.getFinalState());
        yield (feeVnd / 1000.0) * votSecondsPer1000Vnd;
      }
      default -> 0.0;
    };
    return extraSeconds > 0.0 ? Cost.costOfSeconds(extraSeconds) : Cost.ZERO;
  }

  /**
   * [Hanoi Phase 3] Truy ngược chuỗi {@link State} để đọc biểu phí gửi xe máy VND thực tế từ
   * {@link VehicleParkingEdge} đã đi qua (hoặc fallback về mặc định 5.000đ nếu chưa khai báo).
   * Tách biệt hoàn toàn chi phí tiền tệ tại đây thay vì cộng/trừ ngầm trong {@code VehicleParkingEdge}.
   */
  private static int resolveMotorbikeParkingFeeVnd(State finalState) {
    for (State state = finalState; state != null; state = state.getBackState()) {
      if (state.getBackEdge() instanceof VehicleParkingEdge parkingEdge) {
        int feeVnd = parkingEdge.getVehicleParking().getMotorbikeFeeVnd();
        if (feeVnd >= 0) {
          return feeVnd;
        }
      }
    }
    return MOTORBIKE_PARKING_FEE_VND;
  }
}
