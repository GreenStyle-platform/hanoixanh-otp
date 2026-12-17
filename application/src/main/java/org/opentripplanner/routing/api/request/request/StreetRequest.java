package org.opentripplanner.routing.api.request.request;

import java.io.Serializable;
import java.time.Duration;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import javax.annotation.Nullable;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.utils.tostring.ToStringBuilder;

public class StreetRequest implements Serializable {

  public static final StreetRequest DEFAULT = new StreetRequest(StreetMode.WALK);

  private final StreetMode mode;

  /**
   * [Hanoi Phase 3] Tập hợp phương thức cho phép chạy hợp nhất đa phương thức
   * (Multi-Mode Access/Egress Union) trong 1 truy vấn RAPTOR duy nhất.
   */
  private final Set<StreetMode> modes;

  /**
   * [Hanoi Phase 3] Bật/tắt thuật toán cắt tỉa trạm phân cấp {@code StopHierarchyIndex}
   * (mặc định {@code true}; cho phép tắt để chạy benchmark đối chứng P3a vs P3b).
   */
  private final boolean hubPruningEnabled;

  @Nullable
  private final Duration rentalDuration;

  public StreetRequest(StreetMode mode, Duration rentalDuration) {
    this(mode, Set.of(mode), rentalDuration, true);
  }

  public StreetRequest(StreetMode mode) {
    this(mode, Set.of(mode), null, true);
  }

  /**
   * [Hanoi Phase 3] Constructor đầy đủ hỗ trợ Multi-Mode Union và cờ bật/tắt Hub Pruning.
   */
  public StreetRequest(
    StreetMode primaryMode,
    Collection<StreetMode> additionalModes,
    @Nullable Duration rentalDuration,
    boolean hubPruningEnabled
  ) {
    this.mode = Objects.requireNonNull(primaryMode);
    var ordered = new LinkedHashSet<StreetMode>();
    ordered.add(primaryMode);
    if (additionalModes != null) {
      ordered.addAll(additionalModes);
    }
    this.modes = Collections.unmodifiableSet(ordered);
    this.rentalDuration = rentalDuration;
    this.hubPruningEnabled = hubPruningEnabled;
  }

  /**
   * [Hanoi Phase 3] Tạo {@link StreetRequest} hợp nhất nhiều phương thức chặng đầu/cuối
   * (ví dụ {@code WALK, MOTORBIKE_TO_PARK}).
   */
  public static StreetRequest ofModes(Collection<StreetMode> modes) {
    if (modes == null || modes.isEmpty()) {
      return DEFAULT;
    }
    var iterator = modes.iterator();
    StreetMode primary = iterator.next();
    return new StreetRequest(primary, modes, null, true);
  }

  public StreetMode mode() {
    return mode;
  }

  /**
   * [Hanoi Phase 3] Trả về tập phương thức đường bộ được bật cho chặng này.
   */
  public Set<StreetMode> modes() {
    return modes;
  }

  /**
   * [Hanoi Phase 3] Trả về {@code true} nếu đang bật chế độ Multi-Mode Union (&ge; 2 mode).
   */
  public boolean isMultiMode() {
    return modes.size() > 1;
  }

  /**
   * [Hanoi Phase 3] Kiểm tra có bật {@code Hierarchical Hub Stop Pruning} hay không.
   */
  public boolean isHubPruningEnabled() {
    return hubPruningEnabled;
  }

  /**
   * [Hanoi Phase 3] Tạo bản sao bật/tắt {@code Hierarchical Hub Stop Pruning} (phục vụ benchmark
   * đối chứng P3a tắt pruning so với P3b bật pruning).
   */
  public StreetRequest withHubPruning(boolean enabled) {
    if (this.hubPruningEnabled == enabled) {
      return this;
    }
    return new StreetRequest(this.mode, this.modes, this.rentalDuration, enabled);
  }

  /**
   * An assumed duration of the car rental trip, to make sure the vehicle is available during this time.
   * The rentalDuration only apply to free-floating vehicles in a direct search. Access and egress is not supported.
   */
  @Nullable
  public Duration rentalDuration() {
    return rentalDuration;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    StreetRequest that = (StreetRequest) o;
    return (
      mode == that.mode &&
      hubPruningEnabled == that.hubPruningEnabled &&
      Objects.equals(modes, that.modes) &&
      Objects.equals(rentalDuration, that.rentalDuration)
    );
  }

  @Override
  public int hashCode() {
    return Objects.hash(mode, modes, hubPruningEnabled, rentalDuration);
  }

  @Override
  public String toString() {
    var builder = ToStringBuilder.ofEmbeddedType()
      .addEnum("mode", mode, DEFAULT.mode)
      .addDuration("rentalDuration", rentalDuration, DEFAULT.rentalDuration);
    if (isMultiMode()) {
      builder.addCol("modes", modes);
    }
    if (!hubPruningEnabled) {
      builder.addBoolIfTrue("hubPruningDisabled", true);
    }
    return builder.toString();
  }
}
