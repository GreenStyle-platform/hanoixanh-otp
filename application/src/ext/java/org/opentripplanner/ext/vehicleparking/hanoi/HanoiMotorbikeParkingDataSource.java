package org.opentripplanner.ext.vehicleparking.hanoi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.opentripplanner.core.model.i18n.NonLocalizedString;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.framework.io.HttpHeaders;
import org.opentripplanner.framework.io.OtpHttpClientFactory;
import org.opentripplanner.framework.json.ObjectMappers;
import org.opentripplanner.service.vehicleparking.model.VehicleParking;
import org.opentripplanner.service.vehicleparking.model.VehicleParkingSpaces;
import org.opentripplanner.service.vehicleparking.model.VehicleParkingState;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.updater.spi.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * [Hanoi Phase 3] Nguồn dữ liệu bãi giữ xe máy Park &amp; Ride ({@code MOTORBIKE_TO_PARK})
 * quanh các ga Metro 2A, Tuyến 3 và các Hub trung chuyển lớn tại Hà Nội.
 * <p>
 * Đọc GeoJSON từ đường dẫn cấu hình hoặc fallback về tệp classpath
 * {@code hanoi/hanoi_motorbike_parking.geojson}, sau đó chuyển thành danh sách
 * {@link VehicleParking} mang tag {@code MOTORBIKE} và phí gửi {@code fee:5000}.
 */
public class HanoiMotorbikeParkingDataSource implements DataSource<VehicleParking> {

  private static final Logger LOG = LoggerFactory.getLogger(HanoiMotorbikeParkingDataSource.class);

  /** Đường dẫn tài nguyên GeoJSON mặc định đóng gói sẵn trong ứng dụng. */
  public static final String DEFAULT_RESOURCE_PATH = "hanoi/hanoi_motorbike_parking.geojson";
  /** Phí gửi xe máy tiêu chuẩn mặc định tại các bãi P&amp;R Hà Nội (5.000 VND). */
  private static final int DEFAULT_FEE_VND = 5000;
  /** Sức chứa mặc định nếu GeoJSON không khai báo trường {@code capacity}. */
  private static final int DEFAULT_CAPACITY = 150;
  private static final ObjectMapper OBJECT_MAPPER = ObjectMappers.ignoringExtraFields();

  private final HanoiMotorbikeParkingUpdaterParameters parameters;
  private List<VehicleParking> parkingLots = List.of();

  public HanoiMotorbikeParkingDataSource(HanoiMotorbikeParkingUpdaterParameters parameters) {
    this.parameters = parameters;
  }

  /**
   * Nạp lại danh sách bãi giữ xe máy từ nguồn GeoJSON đã cấu hình.
   */
  @Override
  public boolean update() {
    try {
      JsonNode root = readGeoJsonRoot();
      if (root == null) {
        return false;
      }
      this.parkingLots = parseFeatureCollection(root, parameters.feedId());
      return true;
    } catch (Exception e) {
      LOG.error("Không thể nạp dữ liệu bãi giữ xe máy Hà Nội từ {}", parameters.url(), e);
      return false;
    }
  }

  @Override
  public List<VehicleParking> getUpdates() {
    return List.copyOf(parkingLots);
  }

  /**
   * Phân tích GeoJSON FeatureCollection thành danh sách {@link VehicleParking} mang nhãn
   * {@link VehicleParking#MOTORBIKE_TAG}. Tách hàm tĩnh để dễ kiểm thử trực tiếp.
   */
  public static List<VehicleParking> parseFeatureCollection(JsonNode root, String feedId) {
    List<VehicleParking> result = new ArrayList<>();
    JsonNode features = root.path("features");
    if (!features.isArray()) {
      return result;
    }
    for (JsonNode feature : features) {
      JsonNode coords = feature.path("geometry").path("coordinates");
      if (!coords.isArray() || coords.size() < 2) {
        continue;
      }
      double lon = coords.get(0).asDouble();
      double lat = coords.get(1).asDouble();

      JsonNode props = feature.path("properties");
      String rawId = props.path("id").asText("pr_" + result.size());
      String rawName = props.path("name").asText("Bai gui xe may " + rawId);
      int capacity = props.path("capacity").asInt(DEFAULT_CAPACITY);
      int feeVnd = props.path("feeVnd").asInt(DEFAULT_FEE_VND);

      var lotId = new FeedScopedId(feedId, rawId);
      var name = new NonLocalizedString(rawName);
      var coord = new WgsCoordinate(lat, lon);

      // Tạo lối vào cho phép đi bộ và xe 2 bánh, tắt carAccessible để tách khỏi bãi ô tô.
      VehicleParking.VehicleParkingEntranceCreator entrance = builder ->
        builder
          .entranceId(new FeedScopedId(feedId, rawId + "/entrance"))
          .name(name)
          .coordinate(coord)
          .walkAccessible(true)
          .carAccessible(false);

      // [Hanoi Phase 3] Tách biệt hoàn toàn bãi giữ xe máy với bãi xe đạp:
      // dùng trường motorbikeSpaces/motorbikePlaces và lưu trực tiếp motorbikeFeeVnd
      // thay vì mượn bicycleSpaces hay bicyclePlaces.
      var spaces = VehicleParkingSpaces.of().motorbikeSpaces(capacity).build();
      var parking = VehicleParking.of()
        .id(lotId)
        .name(name)
        .coordinate(coord)
        .tags(Set.of(VehicleParking.MOTORBIKE_TAG, "fee:" + feeVnd))
        .motorbikePlaces(true)
        .motorbikeFeeVnd(feeVnd)
        .bicyclePlaces(false)
        .carPlaces(false)
        .capacity(spaces)
        .availability(spaces)
        .state(VehicleParkingState.OPERATIONAL)
        .entrance(entrance)
        .build();

      result.add(parking);
    }
    return result;
  }

  private JsonNode readGeoJsonRoot() throws IOException {
    String url = parameters.url();
    if (url != null && !url.isBlank()) {
      if (url.startsWith("http://") || url.startsWith("https://")) {
        var client = new OtpHttpClientFactory().create(LOG);
        return client.getAndMap(
          URI.create(url),
          Duration.ofSeconds(15),
          HttpHeaders.empty(),
          response -> OBJECT_MAPPER.readTree(response.body())
        );
      }
      if (url.startsWith("file://")) {
        Path filePath = Path.of(URI.create(url));
        try (InputStream is = Files.newInputStream(filePath)) {
          return OBJECT_MAPPER.readTree(is);
        }
      }
      Path localPath = Path.of(url);
      if (Files.exists(localPath)) {
        try (InputStream is = Files.newInputStream(localPath)) {
          return OBJECT_MAPPER.readTree(is);
        }
      }
    }
    try (
      InputStream is = HanoiMotorbikeParkingDataSource.class
        .getClassLoader()
        .getResourceAsStream(DEFAULT_RESOURCE_PATH)
    ) {
      if (is == null) {
        return null;
      }
      return OBJECT_MAPPER.readTree(is);
    }
  }
}
