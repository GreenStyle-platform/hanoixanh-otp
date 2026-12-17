package org.opentripplanner.apis.transmodel.mapping;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.opentripplanner.routing.api.request.RequestModes;
import org.opentripplanner.routing.api.request.RequestModesBuilder;
import org.opentripplanner.street.model.StreetMode;

class RequestStreetModesMapper {

  private static final Predicate<StreetMode> IS_BIKE_OR_CAR = m ->
    m == StreetMode.BIKE || m == StreetMode.CAR;
  private static final String ACCESS_MODE_KEY = "accessMode";
  // [Hanoi Phase 3] Khóa đầu vào cho chế độ hợp nhất nhiều phương thức chặng đầu
  private static final String ACCESS_MODES_KEY = "accessModes";
  private static final String EGRESS_MODE_KEY = "egressMode";
  private static final String DIRECT_MODE_KEY = "directMode";

  /**
   * Maps GraphQL Modes input type to RequestModes.
   * <p>
   * This only maps access, egress, direct & transfer modes. Transport modes are set using filters.
   */
  static RequestModes mapRequestStreetModes(Map<String, ?> modesInput) {
    RequestModesBuilder mBuilder = RequestModes.of();

    // [Hanoi Phase 3] Nếu client gửi accessModes (multi-mode), lấy phần tử đầu làm accessMode fallback
    List<StreetMode> multiAccess = mapAccessModes(modesInput);
    final StreetMode accessMode = multiAccess.isEmpty()
      ? (StreetMode) modesInput.get(ACCESS_MODE_KEY)
      : multiAccess.getFirst();
    ensureValueAndSet(accessMode, mBuilder::withAccessMode);
    ensureValueAndSet((StreetMode) modesInput.get(EGRESS_MODE_KEY), mBuilder::withEgressMode);
    ensureValueAndSet((StreetMode) modesInput.get(DIRECT_MODE_KEY), mBuilder::withDirectMode);
    // The only cases in which the transferMode isn't WALK are when the accessMode is either BIKE or CAR.
    // In these cases, the transferMode is the same as the accessMode. This check is not strictly necessary
    // if there is a need for more freedom for specifying the transferMode.
    Optional.ofNullable(accessMode).filter(IS_BIKE_OR_CAR).ifPresent(mBuilder::withTransferMode);

    return mBuilder.build();
  }

  /**
   * [Hanoi Phase 3] Trích xuất danh sách {@code accessModes} từ GraphQL {@code Modes} input
   * (lọc bỏ giá trị null / không hợp lệ cho access và giữ nguyên thứ tự không trùng lặp).
   */
  static List<StreetMode> mapAccessModes(Map<String, ?> modesInput) {
    if (modesInput == null) {
      return List.of();
    }
    Object raw = modesInput.get(ACCESS_MODES_KEY);
    if (!(raw instanceof List<?> list) || list.isEmpty()) {
      return List.of();
    }
    var distinct = new LinkedHashSet<StreetMode>();
    for (Object item : list) {
      if (item instanceof StreetMode mode && mode.accessAllowed()) {
        distinct.add(mode);
      }
    }
    return List.copyOf(distinct);
  }

  /**
   * Use the provided consumer to apply the StreetMode if it's non-null, otherwise apply NOT_SET.
   *
   * @param streetMode
   * @param consumer
   */
  private static void ensureValueAndSet(StreetMode streetMode, Consumer<StreetMode> consumer) {
    consumer.accept(streetMode == null ? StreetMode.NOT_SET : streetMode);
  }
}
