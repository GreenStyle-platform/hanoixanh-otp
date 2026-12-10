package org.opentripplanner.osm.wayproperty.specifier;

import java.util.Objects;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.opentripplanner.osm.model.OsmEntity;
import org.opentripplanner.osm.model.TraverseDirection;

/**
 * [Hanoi Phase 1] Bộ so khớp tùy biến cho các ngõ/đường dân sinh có chiều rộng ({@code width})
 * hoặc chiều rộng giới hạn ({@code maxwidth}) nhỏ hơn ngưỡng lưu thông của ô tô 4 bánh.
 * <p>
 * Do hệ thống {@code OsmSpecifier} mặc định của OTP2 chỉ khớp tag chuỗi rời rạc (không hỗ trợ
 * toán tử so sánh số học như {@code width < 2.7}), lớp này parse trực tiếp giá trị số và đơn vị
 * từ OSM tag để phục vụ quy tắc gỡ quyền {@code CAR} trong {@code HanoiMapper}.
 */
public class NarrowRoadWidthSpecifier implements OsmSpecifier {

  /** Tập các cấp đường dân sinh có thể là ngõ/đường nhỏ cần kiểm tra chiều rộng mặt cắt. */
  private static final Set<String> CANDIDATE_HIGHWAYS = Set.of(
    "residential",
    "service",
    "unclassified",
    "living_street",
    "road"
  );

  /** Regex bóc tách giá trị số (dấu chấm hoặc phẩy) kèm đơn vị đo chiều dài phổ biến trên OSM. */
  private static final Pattern WIDTH_PATTERN = Pattern.compile(
    "^\\s*([0-9]+(?:[.,][0-9]+)?)\\s*(m|meter|meters|metre|metres|cm|mm)?\\s*$",
    Pattern.CASE_INSENSITIVE
  );

  private final double maxWidthMeters;
  private final double maxMaxwidthMeters;

  /**
   * Khởi tạo bộ lọc theo ngưỡng chiều rộng tối thiểu cho ô tô.
   *
   * @param maxWidthMeters    Ngưỡng {@code width} (m) — nhỏ hơn ngưỡng này sẽ bị coi là ngõ hẹp.
   * @param maxMaxwidthMeters Ngưỡng {@code maxwidth} (m) — nhỏ hơn ngưỡng này sẽ bị coi là ngõ hẹp.
   */
  public NarrowRoadWidthSpecifier(double maxWidthMeters, double maxMaxwidthMeters) {
    this.maxWidthMeters = maxWidthMeters;
    this.maxMaxwidthMeters = maxMaxwidthMeters;
  }

  /**
   * Chuyển đổi chuỗi giá trị {@code width}/{@code maxwidth} của OSM (ví dụ: {@code "2.2"},
   * {@code "2,2 m"}, {@code "220 cm"}, {@code "1800 mm"}) sang đơn vị mét; trả về rỗng nếu
   * dữ liệu thiếu hoặc không hợp lệ.
   */
  public static OptionalDouble parseWidthMeters(String raw) {
    if (raw == null || raw.isBlank()) {
      return OptionalDouble.empty();
    }
    Matcher matcher = WIDTH_PATTERN.matcher(raw);
    if (!matcher.matches()) {
      return OptionalDouble.empty();
    }
    try {
      // OSM đôi khi dùng dấu phẩy thập phân theo thói quen nhập liệu địa phương.
      double value = Double.parseDouble(matcher.group(1).replace(',', '.'));
      if (value <= 0.0 || !Double.isFinite(value)) {
        return OptionalDouble.empty();
      }
      String unit = matcher.group(2);
      if (unit != null) {
        String lower = unit.toLowerCase();
        if (lower.equals("cm")) {
          value /= 100.0;
        } else if (lower.equals("mm")) {
          value /= 1000.0;
        }
      }
      return OptionalDouble.of(value);
    } catch (NumberFormatException e) {
      return OptionalDouble.empty();
    }
  }

  /**
   * Trả về điểm khớp {@code 1} nếu đường thuộc nhóm dân sinh có chiều rộng nhỏ hơn ngưỡng
   * (để Mixin gỡ quyền {@code CAR}); trả về {@code 0} nếu không khớp hoặc có tag cho phép
   * ô tô tường minh ({@code motorcar=yes} / {@code motor_vehicle=yes}).
   */
  @Override
  public int matchScore(OsmEntity way, TraverseDirection direction) {
    String highway = way.getTag("highway");
    if (highway == null || !CANDIDATE_HIGHWAYS.contains(highway.toLowerCase())) {
      return 0;
    }
    if (way.isTagTrue("motorcar") || way.isTagTrue("motor_vehicle")) {
      return 0;
    }

    OptionalDouble width = parseWidthMeters(way.getTag("width"));
    if (width.isPresent() && width.getAsDouble() < maxWidthMeters) {
      return 1;
    }
    OptionalDouble maxwidth = parseWidthMeters(way.getTag("maxwidth"));
    if (maxwidth.isPresent() && maxwidth.getAsDouble() < maxMaxwidthMeters) {
      return 1;
    }
    return 0;
  }

  /** Mô tả ngắn gọn quy tắc cho hệ thống sinh tài liệu tự động ({@code OsmMapperDocTest}). */
  @Override
  public String toDocString() {
    return String.format(
      "narrow_road(width<%.2fm|maxwidth<%.2fm)",
      maxWidthMeters,
      maxMaxwidthMeters
    );
  }

  @Override
  public boolean equals(Object o) {
    if (!(o instanceof NarrowRoadWidthSpecifier that)) {
      return false;
    }
    return (
      Double.compare(maxWidthMeters, that.maxWidthMeters) == 0 &&
      Double.compare(maxMaxwidthMeters, that.maxMaxwidthMeters) == 0
    );
  }

  @Override
  public int hashCode() {
    return Objects.hash(maxWidthMeters, maxMaxwidthMeters);
  }
}
