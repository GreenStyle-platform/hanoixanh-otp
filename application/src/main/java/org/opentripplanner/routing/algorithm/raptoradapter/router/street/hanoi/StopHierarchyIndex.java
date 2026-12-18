package org.opentripplanner.routing.algorithm.raptoradapter.router.street.hanoi;

import java.text.Normalizer;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.street.geometry.SphericalDistanceLibrary;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.vertex.VehicleParkingEntranceVertex;
import org.opentripplanner.transit.model.basic.TransitMode;
import org.opentripplanner.transit.model.network.Route;
import org.opentripplanner.transit.model.network.TripPattern;
import org.opentripplanner.transit.model.site.StopLocation;
import org.opentripplanner.transit.model.timetable.FrequencyEntry;
import org.opentripplanner.transit.model.timetable.TripTimes;
import org.opentripplanner.transit.service.TransitService;

/**
 * [Hanoi Phase 3] Chỉ mục phân cấp toàn bộ trạm GTFS Hà Nội thành 3 tầng ({@link StopHierarchyTier})
 * phục vụ thuật toán {@code Hierarchical Hub Stop Pruning} trong {@code AccessEgressRouter}.
 * <p>
 * Chỉ mục được tính 1 lần cho mỗi cặp {@code (TransitService, Graph)} và lưu cache an toàn luồng
 * để không lặp lại chi phí quét đồ thị trên từng request định tuyến.
 */
public class StopHierarchyIndex {

  /** Ngưỡng số tuyến khác nhau tối thiểu để một trạm buýt được nâng lên Tầng 2. */
  public static final int TIER_2_MIN_ROUTE_COUNT = 4;
  /**
   * Ngưỡng tổng số lượt xe trong 2 giờ cao điểm sáng (07:00–09:00) để đạt tần suất gộp
   * &le; 5 phút/chuyến (120 phút / 5 phút = 24 lượt).
   */
  public static final int TIER_2_MIN_PEAK_DEPARTURES = 24;
  /** Bán kính (mét) ghép trạm GTCC với bãi giữ xe máy P&amp;R. */
  public static final double MOTORBIKE_PARKING_PROXIMITY_METERS = 250.0;

  private static final int PEAK_MORNING_START_SEC = 7 * 3600;
  private static final int PEAK_MORNING_END_SEC = 9 * 3600;

  /** Danh sách tên chuẩn hóa không dấu của các đầu mối trung chuyển lớn tại Hà Nội. */
  private static final List<String> MAJOR_HANOI_HUB_KEYWORDS = List.of(
    "cau giay",
    "kim ma",
    "long bien",
    "ga ha noi",
    "my dinh",
    "giap bat",
    "yen nghia",
    "gia lam",
    "nuoc ngam",
    "cat linh",
    "nhon"
  );

  /** Cache theo đối tượng Graph để tránh rebuild chỉ mục trên mỗi request realtime. */
  private static final Map<Graph, StopHierarchyIndex> INDEX_CACHE = Collections.synchronizedMap(
    new WeakHashMap<>()
  );

  private final Map<FeedScopedId, StopHierarchyTier> tierByStopId;
  private final Set<FeedScopedId> stopsNearMotorbikeParking;
  private final boolean hasMotorbikeParkingLots;

  public StopHierarchyIndex(
    Map<FeedScopedId, StopHierarchyTier> tierByStopId,
    Set<FeedScopedId> stopsNearMotorbikeParking,
    boolean hasMotorbikeParkingLots
  ) {
    this.tierByStopId = Map.copyOf(tierByStopId);
    this.stopsNearMotorbikeParking = Set.copyOf(stopsNearMotorbikeParking);
    this.hasMotorbikeParkingLots = hasMotorbikeParkingLots;
  }

  /**
   * Lấy hoặc xây dựng {@link StopHierarchyIndex} cho {@code transitService} và {@code graph}.
   * Nếu chưa có bãi giữ xe máy tại thời điểm cache ban đầu nhưng sau đó updater
   * đã nạp thêm đỉnh vào {@code graph}, chỉ mục sẽ được làm mới tự động.
   */
  public static StopHierarchyIndex of(
    @Nullable TransitService transitService,
    @Nullable Graph graph
  ) {
    if (transitService == null || graph == null) {
      return empty();
    }
    boolean currentHasPr = graph
      .getVerticesOfType(VehicleParkingEntranceVertex.class)
      .stream()
      .anyMatch(v -> v.getVehicleParking().hasMotorbikePlaces());

    StopHierarchyIndex cached = INDEX_CACHE.get(graph);
    if (cached != null && cached.hasMotorbikeParkingLots == currentHasPr) {
      return cached;
    }

    StopHierarchyIndex built = build(transitService, graph);
    INDEX_CACHE.put(graph, built);
    return built;
  }

  /** Tạo chỉ mục rỗng an toàn dùng khi không có dữ liệu transit. */
  public static StopHierarchyIndex empty() {
    return new StopHierarchyIndex(Map.of(), Set.of(), false);
  }

  /**
   * Xây dựng chỉ mục phân cấp cho toàn bộ {@link StopLocation} trong {@code transitService}.
   */
  public static StopHierarchyIndex build(TransitService transitService, Graph graph) {
    List<VehicleParkingEntranceVertex> motorbikeParkingVertices = graph
      .getVerticesOfType(VehicleParkingEntranceVertex.class)
      .stream()
      .filter(v -> v.getVehicleParking().hasMotorbikePlaces())
      .toList();

    Map<FeedScopedId, StopHierarchyTier> tiers = new HashMap<>();
    Set<FeedScopedId> nearMotorbikePr = new HashSet<>();

    for (StopLocation stop : transitService.listStopLocations()) {
      Collection<TripPattern> patterns = transitService.findPatterns(stop);
      Set<Route> routes = transitService.findRoutes(stop);

      boolean isTier1 = isMajorHubOrMassTransit(stop, patterns, routes);
      boolean motorbikePrNearby = isWithinRadius(
        stop.getCoordinate(),
        motorbikeParkingVertices
          .stream()
          .map(v -> new WgsCoordinate(v.getLat(), v.getLon()))
          .toList(),
        MOTORBIKE_PARKING_PROXIMITY_METERS
      );

      if (motorbikePrNearby) {
        nearMotorbikePr.add(stop.getId());
      }

      StopHierarchyTier tier;
      if (isTier1) {
        tier = StopHierarchyTier.TIER_1_MASS_TRANSIT_HUB;
      } else if (
        routes.size() >= TIER_2_MIN_ROUTE_COUNT ||
        countMorningPeakDepartures(stop, patterns) >= TIER_2_MIN_PEAK_DEPARTURES ||
        motorbikePrNearby
      ) {
        tier = StopHierarchyTier.TIER_2_TRUNK_OR_PARKING;
      } else {
        tier = StopHierarchyTier.TIER_3_LOCAL_BUS;
      }
      tiers.put(stop.getId(), tier);
    }

    return new StopHierarchyIndex(
      tiers,
      nearMotorbikePr,
      !motorbikeParkingVertices.isEmpty()
    );
  }

  /** Trả về tầng của trạm theo {@code stopId}, mặc định {@code TIER_3_LOCAL_BUS}. */
  public StopHierarchyTier tierOf(FeedScopedId stopId) {
    return tierByStopId.getOrDefault(stopId, StopHierarchyTier.TIER_3_LOCAL_BUS);
  }

  /** Kiểm tra trạm có nằm trong bán kính 250m quanh bãi giữ xe máy P&amp;R hay không. */
  public boolean isNearMotorbikeParking(FeedScopedId stopId) {
    return stopsNearMotorbikeParking.contains(stopId);
  }

  public boolean hasMotorbikeParkingLots() {
    return hasMotorbikeParkingLots;
  }

  public int totalStopsIndexed() {
    return tierByStopId.size();
  }

  /**
   * Kiểm tra một trạm có thuộc Tầng 1 (Metro / BRT / Hub trung chuyển lớn Hà Nội) hay không.
   */
  static boolean isMajorHubOrMassTransit(
    StopLocation stop,
    Collection<TripPattern> patterns,
    Collection<Route> routes
  ) {
    for (TripPattern pattern : patterns) {
      TransitMode mode = pattern.getMode();
      if (
        mode == TransitMode.SUBWAY ||
        mode == TransitMode.RAIL ||
        mode == TransitMode.MONORAIL ||
        mode == TransitMode.TRAM
      ) {
        return true;
      }
    }
    for (Route route : routes) {
      String shortName = route.getShortName() != null ? route.getShortName() : "";
      String longName = route.getLongName() != null ? route.getLongName().toString() : "";
      if (
        shortName.toUpperCase(Locale.ROOT).contains("BRT") ||
        longName.toUpperCase(Locale.ROOT).contains("BRT")
      ) {
        return true;
      }
    }
    if (stop.getName() != null) {
      String normalizedName = normalizeVietnamese(stop.getName().toString());
      for (String keyword : MAJOR_HANOI_HUB_KEYWORDS) {
        if (normalizedName.contains(keyword)) {
          return true;
        }
      }
    }
    return false;
  }

  /**
   * Đếm tổng số lượt chuyến đi qua {@code stop} trong khung giờ cao điểm sáng 07:00–09:00
   * (hỗ trợ cả chuyến rời rạc {@code TripTimes} lẫn khối tần suất {@code FrequencyEntry}).
   */
  static int countMorningPeakDepartures(StopLocation stop, Collection<TripPattern> patterns) {
    int count = 0;
    for (TripPattern pattern : patterns) {
      int stopPos = pattern.findStopPosition(stop);
      if (stopPos < 0) {
        continue;
      }
      var timetable = pattern.getScheduledTimetable();
      for (TripTimes tt : timetable.getTripTimes()) {
        int dep = tt.getScheduledDepartureTime(stopPos);
        if (dep >= PEAK_MORNING_START_SEC && dep <= PEAK_MORNING_END_SEC) {
          count++;
        }
      }
      for (FrequencyEntry fe : timetable.getFrequencyEntries()) {
        int headway = fe.headwaySeconds();
        if (headway <= 0) {
          continue;
        }
        int offset = fe.tripTimes().getScheduledDepartureTime(stopPos) -
          fe.tripTimes().getScheduledDepartureTime(0);
        int windowStart = Math.max(PEAK_MORNING_START_SEC, fe.startTime() + offset);
        int windowEnd = Math.min(PEAK_MORNING_END_SEC, fe.endTime() + offset);
        if (windowEnd >= windowStart) {
          count += ((windowEnd - windowStart) / headway) + 1;
        }
      }
    }
    return count;
  }

  private static boolean isWithinRadius(
    @Nullable WgsCoordinate center,
    List<WgsCoordinate> candidates,
    double radiusMeters
  ) {
    if (center == null || candidates.isEmpty()) {
      return false;
    }
    for (WgsCoordinate candidate : candidates) {
      double dist = SphericalDistanceLibrary.fastDistance(
        center.asJtsCoordinate(),
        candidate.asJtsCoordinate()
      );
      if (dist <= radiusMeters) {
        return true;
      }
    }
    return false;
  }

  /** Chuẩn hóa chuỗi tiếng Việt về chữ thường không dấu để khớp từ khóa tên Hub. */
  static String normalizeVietnamese(String input) {
    String decomposed = Normalizer.normalize(input, Normalizer.Form.NFD);
    return decomposed
      .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
      .replace('đ', 'd')
      .replace('Đ', 'd')
      .toLowerCase(Locale.ROOT);
  }
}
