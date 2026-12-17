package org.opentripplanner.street.search;

import java.util.EnumSet;

public enum TraverseMode {
  WALK,
  BICYCLE,
  SCOOTER,
  CAR,
  /**
   * [Hanoi Phase 3] Thực thể xe máy 2 bánh có động cơ độc lập, tách biệt hoàn toàn với
   * xe đạp ({@link #BICYCLE}) và xe trượt điện ({@link #SCOOTER}).
   */
  MOTORBIKE,
  FLEX;

  private static final EnumSet<TraverseMode> STREET_MODES = EnumSet.of(
    WALK,
    BICYCLE,
    SCOOTER,
    CAR,
    MOTORBIKE
  );

  public boolean isOnStreetNonTransit() {
    return STREET_MODES.contains(this);
  }

  /**
   * For the purposes of this check, we pretend that flex is like a car.
   */
  public boolean isDrivingIsh() {
    return this == CAR || this == FLEX;
  }

  /**
   * For the purposes of this check, we pretend that scootering is like cycling.
   */
  public boolean isCyclingIsh() {
    return this == BICYCLE || this == SCOOTER;
  }

  /**
   * [Hanoi Phase 3] Kiểm tra chế độ duyệt có phải là xe máy 2 bánh có động cơ hay không.
   */
  public boolean isMotorbike() {
    return this == MOTORBIKE;
  }

  public boolean isWalking() {
    return this == WALK;
  }
}
