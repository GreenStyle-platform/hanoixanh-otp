package org.opentripplanner.routing.algorithm.raptoradapter.router;

import static org.opentripplanner.routing.algorithm.raptoradapter.router.street.AccessEgressType.ACCESS;
import static org.opentripplanner.routing.algorithm.raptoradapter.router.street.AccessEgressType.EGRESS;

import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import javax.annotation.Nullable;
import org.opentripplanner.ext.carpooling.CarpoolingService;
import org.opentripplanner.ext.dataoverlay.configuration.DataOverlayParameterBindings;
import org.opentripplanner.ext.dataoverlay.routing.DataOverlayContext;
import org.opentripplanner.ext.flex.FlexParameters;
import org.opentripplanner.ext.ridehailing.RideHailingAccessShifter;
import org.opentripplanner.ext.ridehailing.RideHailingService;
import org.opentripplanner.framework.application.OTPFeature;
import org.opentripplanner.routing.algorithm.raptoradapter.router.startonboardaccess.RoutingStartOnBoardAccess;
import org.opentripplanner.routing.algorithm.raptoradapter.router.startonboardaccess.TripAndServiceDateResolver;
import org.opentripplanner.routing.algorithm.raptoradapter.router.startonboardaccess.TripLocationResolver;
import org.opentripplanner.routing.algorithm.raptoradapter.router.startonboardaccess.TripScheduleIndexResolver;
import org.opentripplanner.routing.algorithm.raptoradapter.router.street.AccessEgressRouter;
import org.opentripplanner.routing.algorithm.raptoradapter.router.street.AccessEgressType;
import org.opentripplanner.routing.algorithm.raptoradapter.router.street.FlexAccessEgressRouter;
import org.opentripplanner.routing.algorithm.raptoradapter.router.street.hanoi.HanoiAccessEgressCostInjector;
import org.opentripplanner.routing.algorithm.raptoradapter.router.street.hanoi.HanoiStopFilterStrategy;
import org.opentripplanner.routing.algorithm.raptoradapter.router.street.hanoi.StopHierarchyIndex;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.RoutingAccessEgress;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.mappers.AccessEgressMapper;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.request.RaptorRoutingRequestTransitData;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.api.request.request.StreetRequest;
import org.opentripplanner.routing.linking.LinkingContext;
import org.opentripplanner.service.streetdetails.StreetDetailsService;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.transfer.regular.RegularTransferService;
import org.opentripplanner.transit.service.TransitService;
import org.opentripplanner.transit.service.TransitServiceResolver;
import org.opentripplanner.utils.time.ServiceDateUtils;

/**
 * This class exposes methods for fetching access and egress legs for a request.
 * An access or egress may be e.g. a walking path to the first transit stop on a route,
 * but could also include other modes such as bicycle, shared mobility, flex or carpooling.
 */
class AccessEgressFetcher {

  private final RouteRequest request;
  private final TransitService transitService;
  private final Graph graph;
  private final RegularTransferService transferService;
  private final StreetDetailsService streetDetailsService;
  private final FlexParameters flexParameters;
  private final List<RideHailingService> rideHailingServices;

  @Nullable
  private final DataOverlayParameterBindings dataOverlayParameterBindings;

  private final ZonedDateTime transitSearchTimeZero;
  private final AdditionalSearchDays additionalSearchDays;
  private final LinkingContext linkingContext;
  private final TransitServiceResolver transitServiceResolver;
  private final AccessEgressMapper accessEgressMapper;
  private final CarpoolingService carpoolingService;
  private final TripScheduleIndexResolver tripScheduleIndexResolver;
  private final TripLocationResolver tripLocationResolver;

  /**
   * Creates an {@code AccessEgressFetcher} for a single route request.
   *
   * @param transitSearchTimeZero the point in time all times in seconds are counted from
   * @param additionalSearchDays  extra search days beyond the departure day, required for flex
   *                              routing
   * @param linkingContext        contains temporary vertices for request locations.
   */
  public AccessEgressFetcher(
    RouteRequest request,
    TransitService transitService,
    Graph graph,
    RegularTransferService transferService,
    StreetDetailsService streetDetailsService,
    FlexParameters flexParameters,
    List<RideHailingService> rideHailingServices,
    @Nullable DataOverlayParameterBindings dataOverlayParameterBindings,
    ZonedDateTime transitSearchTimeZero,
    AdditionalSearchDays additionalSearchDays,
    LinkingContext linkingContext,
    CarpoolingService carpoolingService,
    RaptorRoutingRequestTransitData requestTransitDataProvider
  ) {
    this.request = request;
    this.transitService = transitService;
    this.graph = graph;
    this.transferService = transferService;
    this.streetDetailsService = streetDetailsService;
    this.flexParameters = flexParameters;
    this.rideHailingServices = rideHailingServices;
    this.dataOverlayParameterBindings = dataOverlayParameterBindings;
    this.transitSearchTimeZero = transitSearchTimeZero;
    this.additionalSearchDays = additionalSearchDays;
    this.linkingContext = linkingContext;
    this.carpoolingService = carpoolingService;
    this.transitServiceResolver = new TransitServiceResolver(transitService);
    this.accessEgressMapper = new AccessEgressMapper(transitServiceResolver);
    this.tripScheduleIndexResolver = new TripScheduleIndexResolver(requestTransitDataProvider);
    this.tripLocationResolver = new TripLocationResolver(transitService);
  }

  Collection<? extends RoutingAccessEgress> fetchAccess() {
    if (request.isStartOnBoardAccessRequest()) {
      return List.of(fetchStartOnBoardAccess());
    }
    return fetchAccessEgresses(ACCESS);
  }

  Collection<? extends RoutingAccessEgress> fetchEgress() {
    return fetchAccessEgresses(EGRESS);
  }

  RoutingStartOnBoardAccess fetchStartOnBoardAccess() {
    var from = request.from();
    var onBoardTripLocation = from != null ? from.tripLocation() : null;
    if (onBoardTripLocation == null) {
      throw new IllegalArgumentException(
        "Cannot fetch start-on-board-access for a request without an on-board trip location"
      );
    }

    var tripAndServiceDate = new TripAndServiceDateResolver(transitService).resolve(
      onBoardTripLocation.tripOnDateReference()
    );
    var aimedDeparture = onBoardTripLocation.aimedDepartureTime();
    Integer aimedDepartureSeconds =
      aimedDeparture == null
        ? null
        : ServiceDateUtils.secondsSinceStartOfTime(
            ServiceDateUtils.asStartOfService(
              tripAndServiceDate.serviceDate(),
              transitService.getTimeZone()
            ),
            aimedDeparture
          );
    var tripLocation = tripLocationResolver.resolve(
      tripAndServiceDate,
      onBoardTripLocation.stopLocationId(),
      aimedDepartureSeconds
    );

    var tripScheduleIndex = tripScheduleIndexResolver.resolve(tripAndServiceDate, tripLocation);

    return new RoutingStartOnBoardAccess(tripScheduleIndex, tripLocation);
  }

  private Collection<? extends RoutingAccessEgress> fetchAccessEgresses(AccessEgressType type) {
    var streetRequest = type.isAccess() ? request.journey().access() : request.journey().egress();
    Set<StreetMode> modes = streetRequest.modes();

    // Prepare access/egress lists
    var accessBuilder = request.copyOf();

    if (type.isAccess()) {
      accessBuilder.withPreferences(p -> {
        p.withBike(b -> b.withRental(r -> r.withAllowArrivingInRentedVehicleAtDestination(false)));
        p.withCar(c -> c.withRental(r -> r.withAllowArrivingInRentedVehicleAtDestination(false)));
        p.withScooter(s ->
          s.withRental(r -> r.withAllowArrivingInRentedVehicleAtDestination(false))
        );
      });
    }

    var accessRequest = accessBuilder.buildRequest();

    // Trường hợp đơn phương thức: giữ nguyên luồng gốc của OTP2 (chỉ bổ sung Hub Pruning nếu bật).
    if (!streetRequest.isMultiMode()) {
      return fetchSingleModeAccessEgress(
        accessRequest,
        streetRequest.mode(),
        type,
        streetRequest.isHubPruningEnabled()
      );
    }

    // [Hanoi Phase 3] Chế độ Multi-Mode Access/Egress Union:
    // Khởi chạy song song từng mode trong tập {WALK, MOTORBIKE_TO_PARK, ...}
    // thông qua CompletableFuture rồi hợp nhất vào 1 lượt McRangeRaptor duy nhất.
    Map<StreetMode, CompletableFuture<List<RoutingAccessEgress>>> futures = new LinkedHashMap<>();
    for (StreetMode branchMode : modes) {
      futures.put(
        branchMode,
        CompletableFuture.supplyAsync(() ->
          fetchSingleModeAccessEgress(
            accessRequest,
            branchMode,
            type,
            streetRequest.isHubPruningEnabled()
          )
        )
      );
    }

    Map<StreetMode, List<RoutingAccessEgress>> rawByMode = new LinkedHashMap<>();
    try {
      for (var entry : futures.entrySet()) {
        rawByMode.put(entry.getKey(), entry.getValue().join());
      }
    } catch (CompletionException e) {
      if (e.getCause() instanceof RuntimeException re) {
        throw re;
      }
      throw e;
    }

    boolean hasWalkBranch = modes.contains(StreetMode.WALK);
    List<RoutingAccessEgress> walkPaths = rawByMode.getOrDefault(StreetMode.WALK, List.of());
    var accessEgressPreferences = accessRequest.preferences().street().accessEgress();
    var penaltyConfig = accessEgressPreferences.penalty();
    var costInjector = new HanoiAccessEgressCostInjector();

    // Áp penalty riêng cho nhánh WALK trước để lấy mốc c1() chính xác cho Pareto Guard vòng 0.
    List<RoutingAccessEgress> decoratedWalk = hasWalkBranch
      ? costInjector.applyModePenaltyAndVot(
          StreetMode.WALK,
          walkPaths,
          penaltyConfig.valueOf(StreetMode.WALK),
          Map.of()
        )
      : List.of();
    Map<Integer, Integer> minWalkC1ByStop = HanoiAccessEgressCostInjector.indexMinWalkCostByStop(
      decoratedWalk
    );

    List<RoutingAccessEgress> merged = new ArrayList<>(decoratedWalk);
    for (var entry : rawByMode.entrySet()) {
      StreetMode branchMode = entry.getKey();
      if (branchMode == StreetMode.WALK) {
        continue;
      }
      // Khử trùng lặp: nếu tập Union đã có WALK thì bỏ qua các đường thuần đi bộ
      // phát sinh từ nhánh thuê xe / gọi xe để không nạp trùng 2 đường WALK vào vòng 0.
      List<RoutingAccessEgress> modePaths = hasWalkBranch
        ? entry
            .getValue()
            .stream()
            .filter(ae -> !ae.isWalkOnly())
            .toList()
        : entry.getValue();

      merged.addAll(
        costInjector.applyModePenaltyAndVot(
          branchMode,
          modePaths,
          penaltyConfig.valueOf(branchMode),
          minWalkC1ByStop
        )
      );
    }
    return merged;
  }

  private List<RoutingAccessEgress> fetchSingleModeAccessEgress(
    RouteRequest accessRequest,
    StreetMode mode,
    AccessEgressType type,
    boolean hubPruningEnabled
  ) {
    var accessEgressPreferences = accessRequest.preferences().street().accessEgress();
    Duration durationLimit = accessEgressPreferences.maxDuration().valueOf(mode);
    int stopCountLimit = accessEgressPreferences.maxStopCountLimit().limitForMode(mode);

    var dataOverlayContext = DataOverlayContext.listExtensionRequestContexts(
      accessRequest.preferences().system().dataOverlay(),
      dataOverlayParameterBindings
    );

    // [Hanoi Phase 3] Chỉ kích hoạt StopHierarchyIndex khi hubPruningEnabled == true,
    // cờ JVM hệ thống hanoi.hubPruningEnabled (mặc định true) được bật và mode thuộc nhóm 2 bánh.
    HanoiStopFilterStrategy stopFilterStrategy =
      hubPruningEnabled && isHubPruningGloballyEnabled() && shouldApplyHubPruning(mode)
        ? new HanoiStopFilterStrategy(mode, StopHierarchyIndex.of(transitService, graph))
        : null;

    var nearbyStops = AccessEgressRouter.findAccessEgresses(
      accessRequest,
      mode,
      dataOverlayContext,
      type,
      durationLimit,
      stopCountLimit,
      linkingContext,
      stopFilterStrategy
    );
    var accessEgresses = accessEgressMapper.mapNearbyStops(nearbyStops);
    accessEgresses = timeshiftRideHailing(mode, type, accessEgresses);

    var results = new ArrayList<>(accessEgresses);

    // Special handling of flex accesses
    if (OTPFeature.FlexRouting.isOn() && mode == StreetMode.FLEXIBLE) {
      var flexAccessList = FlexAccessEgressRouter.routeAccessEgress(
        accessRequest,
        transitService,
        graph,
        transferService,
        streetDetailsService,
        additionalSearchDays,
        flexParameters,
        dataOverlayContext,
        type,
        linkingContext
      );

      results.addAll(AccessEgressMapper.mapFlexAccessEgresses(flexAccessList));
    }

    if (OTPFeature.CarPooling.isOn() && mode == StreetMode.CARPOOL) {
      var carpoolAccessEgressList = carpoolingService.routeAccessEgress(
        accessRequest,
        new StreetRequest(mode),
        type,
        transitServiceResolver,
        transitSearchTimeZero
      );
      results.addAll(carpoolAccessEgressList);
    }

    return results;
  }

  private static boolean shouldApplyHubPruning(StreetMode mode) {
    return mode == StreetMode.MOTORBIKE_TO_PARK;
  }

  /**
   * [Hanoi Phase 3] Cho phép bật/tắt Hub Stop Pruning ở mức JVM ({@code -Dhanoi.hubPruningEnabled=false})
   * để chạy thí nghiệm đối chứng P3a vs P3b trên cùng {@code otp-shaded.jar} và {@code graph.obj}.
   */
  private static boolean isHubPruningGloballyEnabled() {
    return Boolean.parseBoolean(System.getProperty("hanoi.hubPruningEnabled", "true"));
  }

  /**
   * Given a list of {@code results} shift the access ones that contain driving so that they only
   * start at the time when the ride hailing vehicle can actually be there to pick up passengers.
   * <p>
   * If there are accesses/egresses with only walking, then they remain unchanged.
   * <p>
   * This method is a good candidate to be moved to the access/egress filter chain when that has
   * been added.
   */
  private List<RoutingAccessEgress> timeshiftRideHailing(
    StreetMode branchMode,
    AccessEgressType type,
    List<RoutingAccessEgress> accessEgressList
  ) {
    if (branchMode != StreetMode.CAR_HAILING) {
      return accessEgressList;
    }
    return RideHailingAccessShifter.shiftAccesses(
      type.isAccess(),
      accessEgressList,
      rideHailingServices,
      request,
      Instant.now()
    );
  }
}
