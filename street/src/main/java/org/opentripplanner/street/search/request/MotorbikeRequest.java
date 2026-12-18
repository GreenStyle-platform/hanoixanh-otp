package org.opentripplanner.street.search.request;

import static org.opentripplanner.utils.lang.DoubleUtils.doubleEquals;
import static org.opentripplanner.utils.lang.ObjectUtils.ifNotNull;

import java.time.Duration;
import java.util.Objects;
import java.util.function.Consumer;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.utils.lang.Units;
import org.opentripplanner.utils.tostring.ToStringBuilder;

/**
 * [Hanoi Phase 3] Tham số định tuyến đường bộ dành riêng cho xe máy cá nhân 2 bánh có động cơ
 * ({@code MOTORBIKE_TO_PARK}), tách biệt hoàn toàn khỏi {@link ScooterRequest} và
 * {@link BikeRequest}.
 * <p>
 * {@link #parking} chỉ lưu thời gian và bất tiện vật lý khi gửi/lấy xe máy (180 giây, cost vật lý
 * 0 giây); chi phí tiền mặt VND gửi xe được tách sang tầng tính giá / VoT của
 * {@code HanoiAccessEgressCostInjector}.
 */
public final class MotorbikeRequest {

  /** Thời gian vật lý mặc định cho thao tác gửi/lấy xe máy tại bãi P&amp;R (180 giây). */
  public static final Duration DEFAULT_PARKING_TIME = Duration.ofSeconds(180);

  /** Cấu hình mặc định bất biến cho xe máy 2 bánh. */
  public static final MotorbikeRequest DEFAULT = new MotorbikeRequest();

  private final double reluctance;
  private final ParkingRequest parking;

  private MotorbikeRequest() {
    this.reluctance = 1.5;
    this.parking = ParkingRequest.of()
      .withTime(DEFAULT_PARKING_TIME)
      .withCost(Cost.ZERO)
      .build();
  }

  private MotorbikeRequest(Builder builder) {
    this.reluctance = Units.reluctance(builder.reluctance);
    this.parking = Objects.requireNonNull(builder.parking);
  }

  public static Builder of() {
    return new Builder(DEFAULT);
  }

  public Builder copyOf() {
    return new Builder(this);
  }

  /** Hệ số ngại thời gian di chuyển bằng xe máy (mặc định {@code 1.5}). */
  public double reluctance() {
    return reluctance;
  }

  /** Tham số gửi/lấy xe máy tại bãi P&amp;R (chỉ gồm thời gian &amp; bất tiện vật lý). */
  public ParkingRequest parking() {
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
    MotorbikeRequest that = (MotorbikeRequest) o;
    return doubleEquals(that.reluctance, reluctance) && Objects.equals(parking, that.parking);
  }

  @Override
  public int hashCode() {
    return Objects.hash(reluctance, parking);
  }

  @Override
  public String toString() {
    return ToStringBuilder.of(MotorbikeRequest.class)
      .addNum("reluctance", reluctance, DEFAULT.reluctance)
      .addObj("parking", parking, DEFAULT.parking)
      .toString();
  }

  /** Builder bất biến cho {@link MotorbikeRequest}. */
  @SuppressWarnings("UnusedReturnValue")
  public static class Builder {

    private final MotorbikeRequest original;
    private double reluctance;
    private ParkingRequest parking;

    public Builder(MotorbikeRequest original) {
      this.original = original;
      this.reluctance = original.reluctance;
      this.parking = original.parking;
    }

    public Builder withReluctance(double reluctance) {
      this.reluctance = reluctance;
      return this;
    }

    public Builder withParking(Consumer<ParkingRequest.Builder> body) {
      this.parking = ifNotNull(this.parking, original.parking).copyOf().apply(body).build();
      return this;
    }

    public Builder apply(Consumer<Builder> body) {
      body.accept(this);
      return this;
    }

    public MotorbikeRequest build() {
      var value = new MotorbikeRequest(this);
      return original.equals(value) ? original : value;
    }
  }
}
