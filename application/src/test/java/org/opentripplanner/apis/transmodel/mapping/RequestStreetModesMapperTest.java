package org.opentripplanner.apis.transmodel.mapping;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.opentripplanner.routing.api.request.RequestModes;
import org.opentripplanner.street.model.StreetMode;

class RequestStreetModesMapperTest {

  private static final RequestModes MODES_NOT_SET = RequestModes.of()
    .withAccessMode(StreetMode.NOT_SET)
    .withEgressMode(StreetMode.NOT_SET)
    .withDirectMode(StreetMode.NOT_SET)
    .build();

  @Test
  void testMapRequestModesEmptyMapReturnsDefaults() {
    Map<String, StreetMode> inputModes = Map.of();

    RequestModes mappedModes = RequestStreetModesMapper.mapRequestStreetModes(inputModes);

    assertEquals(MODES_NOT_SET, mappedModes);
  }

  @Test
  void testMapRequestModesScooterRentalAccessSetReturnsDefaultsForOthers() {
    Map<String, StreetMode> inputModes = Map.of("accessMode", StreetMode.SCOOTER_RENTAL);

    RequestModes wantModes = MODES_NOT_SET.copyOf()
      .withAccessMode(StreetMode.SCOOTER_RENTAL)
      .withTransferMode(StreetMode.WALK)
      .withDirectMode(null)
      .build();

    RequestModes mappedModes = RequestStreetModesMapper.mapRequestStreetModes(inputModes);

    assertEquals(wantModes, mappedModes);
  }

  @Test
  void testMapRequestModesBikeAccessSetReturnsDefaultsForOthers() {
    Map<String, StreetMode> inputModes = Map.of("accessMode", StreetMode.BIKE);

    RequestModes wantModes = MODES_NOT_SET.copyOf()
      .withAccessMode(StreetMode.BIKE)
      .withTransferMode(StreetMode.BIKE)
      .withDirectMode(null)
      .build();

    RequestModes mappedModes = RequestStreetModesMapper.mapRequestStreetModes(inputModes);

    assertEquals(wantModes, mappedModes);
  }

  @Test
  void testMapRequestModesEgressSetReturnsDefaultsForOthers() {
    Map<String, StreetMode> inputModes = Map.of("egressMode", StreetMode.CAR);

    RequestModes wantModes = MODES_NOT_SET.copyOf()
      .withEgressMode(StreetMode.CAR)
      .withDirectMode(null)
      .build();

    RequestModes mappedModes = RequestStreetModesMapper.mapRequestStreetModes(inputModes);

    assertEquals(wantModes, mappedModes);
  }

  @Test
  void testMapRequestModesDirectSetReturnsDefaultsForOthers() {
    Map<String, StreetMode> inputModes = Map.of("directMode", StreetMode.CAR);

    RequestModes wantModes = MODES_NOT_SET.copyOf().withDirectMode(StreetMode.CAR).build();

    RequestModes mappedModes = RequestStreetModesMapper.mapRequestStreetModes(inputModes);

    assertEquals(wantModes, mappedModes);
  }

  /**
   * [Hanoi Phase 3] Kiểm tra map single accessMode = MOTORBIKE_TO_PARK và multi-mode accessModes.
   */
  @Test
  void testMapMotorbikeParkAndMultiAccessModes() {
    Map<String, Object> singleInput = Map.of("accessMode", StreetMode.MOTORBIKE_TO_PARK);
    RequestModes singleMapped = RequestStreetModesMapper.mapRequestStreetModes(singleInput);
    assertEquals(StreetMode.MOTORBIKE_TO_PARK, singleMapped.accessMode);
    assertEquals(StreetMode.WALK, singleMapped.transferMode);

    Map<String, Object> multiInput = Map.of(
      "accessModes",
      List.of(StreetMode.WALK, StreetMode.MOTORBIKE_TO_PARK, StreetMode.WALK)
    );
    List<StreetMode> multiModes = RequestStreetModesMapper.mapAccessModes(multiInput);
    assertEquals(List.of(StreetMode.WALK, StreetMode.MOTORBIKE_TO_PARK), multiModes);
    RequestModes multiFallback = RequestStreetModesMapper.mapRequestStreetModes(multiInput);
    assertEquals(StreetMode.WALK, multiFallback.accessMode);
  }
}
