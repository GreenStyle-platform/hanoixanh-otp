package org.opentripplanner.routing.linking;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.opentripplanner.model.GenericLocation;
import org.opentripplanner.street.model.StreetMode;

public class LinkingContextRequestBuilder {

  private final LinkingContextRequest original;
  private GenericLocation from;
  private GenericLocation to;
  private List<GenericLocation> viaLocationsWithCoordinates;
  private StreetMode accessMode;
  private StreetMode egressMode;
  private StreetMode directMode;
  private StreetMode transferMode;
  private Set<StreetMode> accessModes;
  private Set<StreetMode> egressModes;

  public LinkingContextRequestBuilder(LinkingContextRequest original) {
    this.original = original;
    this.from = original.from();
    this.to = original.to();
    this.viaLocationsWithCoordinates = original.viaLocationsWithCoordinates();
    this.accessMode = original.accessMode();
    this.egressMode = original.egressMode();
    this.directMode = original.directMode();
    this.transferMode = original.transferMode();
    this.accessModes = original.accessModes();
    this.egressModes = original.egressModes();
  }

  public LinkingContextRequestBuilder withFrom(GenericLocation from) {
    this.from = from;
    return this;
  }

  public LinkingContextRequestBuilder withTo(GenericLocation to) {
    this.to = to;
    return this;
  }

  public LinkingContextRequestBuilder withViaLocationsWithCoordinates(
    List<GenericLocation> viaLocationsWithCoordinates
  ) {
    this.viaLocationsWithCoordinates = viaLocationsWithCoordinates;
    return this;
  }

  public LinkingContextRequestBuilder withAccessMode(StreetMode accessMode) {
    this.accessMode = accessMode;
    this.accessModes = Set.of(accessMode);
    return this;
  }

  /** [Hanoi Phase 3] Thiết lập tập mode access cho Multi-Mode Union. */
  public LinkingContextRequestBuilder withAccessModes(Collection<StreetMode> accessModes) {
    this.accessModes = accessModes == null ? Set.of() : Set.copyOf(accessModes);
    return this;
  }

  public LinkingContextRequestBuilder withEgressMode(StreetMode egressMode) {
    this.egressMode = egressMode;
    this.egressModes = Set.of(egressMode);
    return this;
  }

  /** [Hanoi Phase 3] Thiết lập tập mode egress cho Multi-Mode Union. */
  public LinkingContextRequestBuilder withEgressModes(Collection<StreetMode> egressModes) {
    this.egressModes = egressModes == null ? Set.of() : Set.copyOf(egressModes);
    return this;
  }

  public LinkingContextRequestBuilder withDirectMode(StreetMode directMode) {
    this.directMode = directMode;
    return this;
  }

  public LinkingContextRequestBuilder withTransferMode(StreetMode transferMode) {
    this.transferMode = transferMode;
    return this;
  }

  public GenericLocation from() {
    return from;
  }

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

  public Set<StreetMode> accessModes() {
    return accessModes;
  }

  public Set<StreetMode> egressModes() {
    return egressModes;
  }

  public LinkingContextRequest build() {
    LinkingContextRequest request = new LinkingContextRequest(this);
    return original.equals(request) ? original : request;
  }
}
