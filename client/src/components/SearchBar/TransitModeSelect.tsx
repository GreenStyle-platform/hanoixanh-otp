import { StreetMode, TransportMode, TripQueryVariables } from '../../gql/graphql.ts';
import MultiSelectDropdown from './MultiSelectDropdown.tsx';
import { useCallback, useMemo } from 'react';

export function TransitModeSelect({
  tripQueryVariables,
  setTripQueryVariables,
}: {
  tripQueryVariables: TripQueryVariables;
  setTripQueryVariables: (tripQueryVariables: TripQueryVariables) => void;
}) {
  const values = useMemo(() => {
    return (
      tripQueryVariables?.modes?.transportModes
        ?.map((transportMode) => transportMode?.transportMode)
        .filter((v) => !!v) || []
    );
  }, [tripQueryVariables.modes?.transportModes]);

  const onChange = useCallback(
    (values: (TransportMode | null | undefined)[]) => {
      const newTransportModes = values
        .filter((v) => v != null)
        .map((v) => ({
          transportMode: v,
        }));

      if (newTransportModes.length === 0) {
        // Remove transportModes entirely when empty
        const updatedModes = { ...tripQueryVariables.modes };
        delete updatedModes.transportModes;

        // Check if modes object has any other properties
        const hasOtherModes =
          updatedModes.directMode ||
          updatedModes.accessMode ||
          (updatedModes.accessModes && updatedModes.accessModes.length > 0) ||
          updatedModes.egressMode;

        setTripQueryVariables({
          ...tripQueryVariables,
          modes: hasOtherModes ? updatedModes : undefined,
        });
      } else {
        const hasAccessModes = tripQueryVariables.modes?.accessModes && tripQueryVariables.modes.accessModes.length > 0;
        const accessMode = hasAccessModes ? undefined : tripQueryVariables.modes?.accessMode || StreetMode.Foot;
        const egressMode = tripQueryVariables.modes?.egressMode || StreetMode.Foot;
        setTripQueryVariables({
          ...tripQueryVariables,
          modes: {
            ...tripQueryVariables.modes,
            transportModes: newTransportModes,
            accessMode: accessMode,
            egressMode: egressMode,
          },
        });
      }
    },
    [tripQueryVariables, setTripQueryVariables],
  );

  return (
    <MultiSelectDropdown
      label="Transit mode"
      options={Object.values(TransportMode).map((mode) => ({
        id: mode,
        label: mode.toString(),
      }))}
      values={values}
      onChange={onChange}
    />
  );
}
