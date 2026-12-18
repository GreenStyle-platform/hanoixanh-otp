package org.opentripplanner.routing.algorithm.raptoradapter.router.street.hanoi;

/**
 * [Hanoi Phase 3] Phân tầng hệ thống điểm dừng/nhà ga GTCC Hà Nội cho thuật toán
 * {@code Hierarchical Hub Stop Pruning}.
 */
public enum StopHierarchyTier {
  /**
   * Tầng 1 — Trục khối lượng lớn &amp; Hub trung chuyển chiến lược: toàn bộ ga Metro
   * ({@code SUBWAY}/{@code RAIL}), toàn bộ nhà chờ BRT 01, và các đầu mối xe buýt lớn
   * (Cầu Giấy, Kim Mã, Long Biên, Ga Hà Nội, Bến xe Mỹ Đình, Giáp Bát, Yên Nghĩa, Gia Lâm,
   * Nước Ngầm).
   */
  TIER_1_MASS_TRANSIT_HUB,

  /**
   * Tầng 2 — Trạm trục chính hoặc trạm có hạ tầng bãi gửi xe máy: có &ge; 4 tuyến đi qua, hoặc
   * tần suất gộp giờ cao điểm sáng &le; 5 phút/chuyến (&ge; 24 chuyến/2h), hoặc nằm trong
   * bán kính 250m quanh bãi giữ xe máy P&amp;R.
   */
  TIER_2_TRUNK_OR_PARKING,

  /**
   * Tầng 3 — Điểm dừng xe buýt địa phương thông thường (~80–85% tổng số trạm).
   * Bị cắt bỏ hoàn toàn với các mode 2 bánh để tránh bùng nổ trạng thái vòng 0 của RAPTOR.
   */
  TIER_3_LOCAL_BUS,
}
