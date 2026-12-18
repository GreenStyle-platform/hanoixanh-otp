package org.opentripplanner.service.vehicleparking.model;

import java.io.Serializable;
import java.util.Objects;
import org.opentripplanner.utils.tostring.ToStringBuilder;

/**
 * The number of spaces by type. {@code null} if unknown.
 */
public class VehicleParkingSpaces implements Serializable {

  /**
   * The number of bicycle spaces.
   */
  private final Integer bicycleSpaces;

  /**
   * The number of car spaces.
   */
  private final Integer carSpaces;

  /**
   * The number of wheelchair accessible (disabled) car spaces.
   */
  private final Integer wheelchairAccessibleCarSpaces;

  /**
   * [Hanoi Phase 3] Số chỗ đỗ dành riêng cho xe máy tại bãi giữ xe P&amp;R (tách khỏi xe đạp).
   */
  private final Integer motorbikeSpaces;

  VehicleParkingSpaces(
    Integer bicycleSpaces,
    Integer carSpaces,
    Integer wheelchairAccessibleCarSpaces
  ) {
    this(bicycleSpaces, carSpaces, wheelchairAccessibleCarSpaces, null);
  }

  VehicleParkingSpaces(
    Integer bicycleSpaces,
    Integer carSpaces,
    Integer wheelchairAccessibleCarSpaces,
    Integer motorbikeSpaces
  ) {
    this.bicycleSpaces = bicycleSpaces;
    this.carSpaces = carSpaces;
    this.wheelchairAccessibleCarSpaces = wheelchairAccessibleCarSpaces;
    this.motorbikeSpaces = motorbikeSpaces;
  }

  public static VehicleParkingSpacesBuilder of() {
    return new VehicleParkingSpacesBuilder();
  }

  public Integer getBicycleSpaces() {
    return bicycleSpaces;
  }

  public Integer getCarSpaces() {
    return carSpaces;
  }

  public Integer getWheelchairAccessibleCarSpaces() {
    return wheelchairAccessibleCarSpaces;
  }

  /** [Hanoi Phase 3] Trả về số chỗ gửi xe máy riêng của bãi đỗ ({@code null} nếu không rõ). */
  public Integer getMotorbikeSpaces() {
    return motorbikeSpaces;
  }

  @Override
  public int hashCode() {
    return Objects.hash(bicycleSpaces, carSpaces, wheelchairAccessibleCarSpaces, motorbikeSpaces);
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    final VehicleParkingSpaces that = (VehicleParkingSpaces) o;
    return (
      Objects.equals(bicycleSpaces, that.bicycleSpaces) &&
      Objects.equals(carSpaces, that.carSpaces) &&
      Objects.equals(wheelchairAccessibleCarSpaces, that.wheelchairAccessibleCarSpaces) &&
      Objects.equals(motorbikeSpaces, that.motorbikeSpaces)
    );
  }

  @Override
  public String toString() {
    return ToStringBuilder.of(VehicleParkingSpaces.class)
      .addNum("carSpaces", carSpaces)
      .addNum("wheelchairAccessibleCarSpaces", wheelchairAccessibleCarSpaces)
      .addNum("bicycleSpaces", bicycleSpaces)
      .addNum("motorbikeSpaces", motorbikeSpaces)
      .toString();
  }

  public static class VehicleParkingSpacesBuilder {

    private Integer bicycleSpaces;
    private Integer carSpaces;
    private Integer wheelchairAccessibleCarSpaces;
    private Integer motorbikeSpaces;

    VehicleParkingSpacesBuilder() {}

    public VehicleParkingSpacesBuilder bicycleSpaces(Integer bicycleSpaces) {
      this.bicycleSpaces = bicycleSpaces;
      return this;
    }

    public VehicleParkingSpacesBuilder carSpaces(Integer carSpaces) {
      this.carSpaces = carSpaces;
      return this;
    }

    public VehicleParkingSpacesBuilder wheelchairAccessibleCarSpaces(
      Integer wheelchairAccessibleCarSpaces
    ) {
      this.wheelchairAccessibleCarSpaces = wheelchairAccessibleCarSpaces;
      return this;
    }

    /** [Hanoi Phase 3] Gán số chỗ giữ xe máy cho bãi đỗ P&amp;R. */
    public VehicleParkingSpacesBuilder motorbikeSpaces(Integer motorbikeSpaces) {
      this.motorbikeSpaces = motorbikeSpaces;
      return this;
    }

    public VehicleParkingSpaces build() {
      return new VehicleParkingSpaces(
        bicycleSpaces,
        carSpaces,
        wheelchairAccessibleCarSpaces,
        motorbikeSpaces
      );
    }
  }
}
