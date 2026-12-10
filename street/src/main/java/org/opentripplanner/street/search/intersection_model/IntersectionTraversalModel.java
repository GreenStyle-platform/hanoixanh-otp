package org.opentripplanner.street.search.intersection_model;

public enum IntersectionTraversalModel {
  SIMPLE,
  CONSTANT,
  /**
   * [Hanoi Phase 1] Mô hình nút giao tối ưu cho Hà Nội, phạt băng ngang đại lộ không đèn/vạch
   * sang đường và ưu tiên cầu vượt bộ hành.
   */
  HANOI,
}
