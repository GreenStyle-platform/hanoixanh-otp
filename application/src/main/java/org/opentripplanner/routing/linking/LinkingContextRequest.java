package org.opentripplanner.routing.linking;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import javax.annotation.Nullable;
import org.opentripplanner.model.GenericLocation;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.utils.tostring.ToStringBuilder;

public class LinkingContextRequest {

  private static final LinkingContextRequest DEFAULT = new LinkingContextRequest();

  private final GenericLocation from;
  private final GenericLocation to;
  private final List<GenericLocation> viaLocationsWithCoordinates;
  private final StreetMode accessMode;
  private final StreetMode egressMode;
  private final StreetMode directMode;
  private final StreetMode transferMode;
  /** [Hanoi Phase 3] Tập hợp các mode access/egress cần gắn cạnh tạm khi Union đa phương thức. */
  private final Set<StreetMode> accessModes;
  private final Set<StreetMode> egressModes;

  private LinkingContextRequest() {
    this.from = null;
    this.to = null;
    this.viaLocationsWithCoordinates = List.of();
    this.accessMode = StreetMode.NOT_SET;
    this.egressMode = StreetMode.NOT_SET;
    this.directMode = StreetMode.NOT_SET;
    this.transferMode = StreetMode.NOT_SET;
    this.accessModes = Set.of(StreetMode.NOT_SET);
    this.egressModes = Set.of(StreetMode.NOT_SET);
  }

  public LinkingContextRequest(LinkingContextRequestBuilder builder) {
    this.from = Objects.requireNonNull(builder.from());
    this.to = builder.to();
    this.viaLocationsWithCoordinates = builder.viaLocationsWithCoordinates();
    this.accessMode = builder.accessMode();
    this.egressMode = builder.egressMode();
    this.directMode = builder.directMode();
    this.transferMode = builder.transferMode();
    this.accessModes = builder.accessModes().isEmpty()
      ? Set.of(this.accessMode)
      : Set.copyOf(builder.accessModes());
    this.egressModes = builder.egressModes().isEmpty()
      ? Set.of(this.egressMode)
      : Set.copyOf(builder.egressModes());
  }

  public static LinkingContextRequestBuilder of() {
    return new LinkingContextRequestBuilder(DEFAULT);
  }

  public LinkingContextRequestBuilder copyOf() {
    return new LinkingContextRequestBuilder(this);
  }

  public GenericLocation from() {
    return from;
  }

  @Nullable
  public GenericLocation to() {
    return to;
  }

  public List<GenericLocation> viaLocationsWithCoordinates() {
    return viaLocationsWithCoordinates;
  }

  public StreetMode accessMode() {
    return accessMode;
  }

  public StreetMode egressMode() {
    return egressMode;
  }

  public StreetMode directMode() {
    return directMode;
  }

  public StreetMode transferMode() {
    return transferMode;
  }

  /** [Hanoi Phase 3] Tập mode access đầy đủ dùng khi gắn cạnh tạm cho Multi-Mode Union. */
  public Set<StreetMode> accessModes() {
    return accessModes;
  }

  /** [Hanoi Phase 3] Tập mode egress đầy đủ dùng khi gắn cạnh tạm cho Multi-Mode Union. */
  public Set<StreetMode> egressModes() {
    return egressModes;
  }

  @Override
  public boolean equals(Object o) {
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    var other = (LinkingContextRequest) o;
    return (
      Objects.equals(from, other.from) &&
      Objects.equals(to, other.to) &&
      Objects.equals(viaLocationsWithCoordinates, other.viaLocationsWithCoordinates) &&
      accessMode == other.accessMode &&
      egressMode == other.egressMode &&
      directMode == other.directMode &&
      transferMode == other.transferMode
    );
  }

  @Override
  public int hashCode() {
    return Objects.hash(
      from,
      to,
      viaLocationsWithCoordinates,
      accessMode,
      egressMode,
      directMode,
      transferMode
    );
  }

  @Override
  public String toString() {
    return ToStringBuilder.of(LinkingContextRequest.class)
      .addObj("from", from, DEFAULT.from)
      .addObj("to", to, DEFAULT.to)
      .addCol("viaLocationsWithCoordinates", viaLocationsWithCoordinates)
      .addEnum("accessMode", accessMode, DEFAULT.accessMode)
      .addEnum("egressMode", egressMode, DEFAULT.egressMode)
      .addEnum("directMode", directMode, DEFAULT.directMode)
      .addEnum("transferMode", transferMode, DEFAULT.transferMode)
      .toString();
  }
}
