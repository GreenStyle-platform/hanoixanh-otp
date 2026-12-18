package org.opentripplanner.ext.vehicleparking.hanoi;

import static org.opentripplanner.updater.vehicle_parking.VehicleParkingUpdaterParameters.UpdateType.FULL;

import java.time.Duration;
import javax.annotation.Nullable;
import org.opentripplanner.updater.vehicle_parking.VehicleParkingSourceType;
import org.opentripplanner.updater.vehicle_parking.VehicleParkingUpdaterParameters;

/**
 * [Hanoi Phase 3] Tham số cấu hình cho updater nạp dữ liệu bãi giữ xe máy P&amp;R Hà Nội
 * từ tệp GeoJSON hoặc endpoint nội bộ.
 *
 * @param configRef Tên tham chiếu cấu hình trong {@code router-config.json}.
 * @param url       Đường dẫn tệp GeoJSON cục bộ hoặc URL HTTP; nếu null/rỗng sẽ dùng resource mặc định.
 * @param feedId    Mã feed định danh nguồn bãi xe (ví dụ {@code "hanoi_pr"}).
 * @param frequency Chu kỳ cập nhật lại dữ liệu bãi giữ xe.
 */
public record HanoiMotorbikeParkingUpdaterParameters(
  String configRef,
  @Nullable String url,
  String feedId,
  Duration frequency
) implements VehicleParkingUpdaterParameters {
  @Override
  public VehicleParkingSourceType sourceType() {
    return VehicleParkingSourceType.HANOI_MOTORBIKE_PARKING;
  }

  @Override
  public UpdateType updateType() {
    return FULL;
  }
}
