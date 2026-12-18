package org.opentripplanner.routing.api.request.preference;

import static org.opentripplanner.utils.lang.DoubleUtils.doubleEquals;
import static org.opentripplanner.utils.lang.ObjectUtils.ifNotNull;

import java.io.Serializable;
import java.time.Duration;
import java.util.Objects;
import java.util.function.Consumer;
import org.opentripplanner.utils.lang.Units;
import org.opentripplanner.utils.tostring.ToStringBuilder;

/**
 * [Hanoi Phase 3] Cấu hình ưu tiên định tuyến dành riêng cho xe máy cá nhân 2 bánh có động cơ
 * ({@code MOTORBIKE_TO_PARK}), tách biệt hoàn toàn với {@link ScooterPreferences} và
 * {@link BikePreferences}.
 * <p>
 * {@link #parking} mặc định thiết lập thời gian gửi/lấy xe máy vật lý {@code 180 giây} và chi phí
 * vật lý {@code Cost.ZERO}; tiền phí gửi xe VND được quy đổi VoT độc lập ở tầng
 * {@code HanoiAccessEgressCostInjector}.
 */
public final class MotorbikePreferences implements Serializable {

  /** Thời gian vật lý mặc định cho thao tác gửi/lấy xe máy tại bãi P&amp;R (180 giây). */
  public static final Duration DEFAULT_PARKING_TIME = Duration.ofSeconds(180);

  /** Cấu hình mặc định bất biến cho xe máy cá nhân. */
  public static final MotorbikePreferences DEFAULT = new MotorbikePreferences();

  private final double reluctance;
  private final VehicleParkingPreferences parking;

  private MotorbikePreferences() {
    this.reluctance = 1.5;
    this.parking = VehicleParkingPreferences.of()
      .withTime(DEFAULT_PARKING_TIME)
      .withCost(0)
      .build();
  }

  private MotorbikePreferences(Builder builder) {
    this.reluctance = Units.reluctance(builder.reluctance);
    this.parking = Objects.requireNonNull(builder.parking);
  }

  public static Builder of() {
    return new Builder(DEFAULT);
  }

  public Builder copyOf() {
    return new Builder(this);
  }

  /** Hệ số ngại thời gian chạy xe máy (mặc định {@code 1.5}). */
  public double reluctance() {
    return reluctance;
  }

  /** Tham số gửi/lấy xe máy tại bãi P&amp;R (thời gian &amp; lọc tag). */
  public VehicleParkingPreferences parking() {
    return parking;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    MotorbikePreferences that = (MotorbikePreferences) o;
    return doubleEquals(that.reluctance, reluctance) && Objects.equals(parking, that.parking);
  }

  @Override
  public int hashCode() {
    return Objects.hash(reluctance, parking);
  }

  @Override
  public String toString() {
    return ToStringBuilder.of(MotorbikePreferences.class)
      .addNum("reluctance", reluctance, DEFAULT.reluctance)
      .addObj("parking", parking, DEFAULT.parking)
      .toString();
  }

  /** Builder bất biến cho {@link MotorbikePreferences}. */
  @SuppressWarnings("UnusedReturnValue")
  public static class Builder {

    private final MotorbikePreferences original;
    private double reluctance;
    private VehicleParkingPreferences parking;

    public Builder(MotorbikePreferences original) {
      this.original = original;
      this.reluctance = original.reluctance;
      this.parking = original.parking;
    }

    public MotorbikePreferences original() {
      return original;
    }

    public double reluctance() {
      return reluctance;
    }

    public Builder withReluctance(double reluctance) {
      this.reluctance = reluctance;
      return this;
    }

    public VehicleParkingPreferences parking() {
      return parking;
    }

    public Builder withParking(Consumer<VehicleParkingPreferences.Builder> body) {
      this.parking = ifNotNull(this.parking, original.parking).copyOf().apply(body).build();
      return this;
    }

    public Builder apply(Consumer<Builder> body) {
      body.accept(this);
      return this;
    }

    public MotorbikePreferences build() {
      var value = new MotorbikePreferences(this);
      return original.equals(value) ? original : value;
    }
  }
}
