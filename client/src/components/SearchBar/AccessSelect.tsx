import { useCallback, useMemo } from 'react';
import { StreetMode, TripQueryVariables } from '../../gql/graphql.ts';
import MultiSelectDropdown from './MultiSelectDropdown.tsx';

export function AccessSelect({
  tripQueryVariables,
  setTripQueryVariables,
}: {
  tripQueryVariables: TripQueryVariables;
  setTripQueryVariables: (tripQueryVariables: TripQueryVariables) => void;
}) {
  // [Hanoi Phase 3] Lấy danh sách chế độ chặng đầu từ accessModes (đa phương thức) hoặc accessMode (đơn lẻ)
  const values = useMemo(() => {
    const multi = tripQueryVariables.modes?.accessModes?.filter((v): v is StreetMode => v != null);
    if (multi && multi.length > 0) {
      return multi;
    }
    return tripQueryVariables.modes?.accessMode ? [tripQueryVariables.modes.accessMode] : [];
  }, [tripQueryVariables.modes]);

  const onChange = useCallback(
    (selected: StreetMode[]) => {
      if (selected.length === 0) {
        const updatedModes = { ...tripQueryVariables.modes };
        delete updatedModes.accessMode;
        delete updatedModes.accessModes;

        const hasOtherModes = updatedModes.directMode || updatedModes.egressMode || updatedModes.transportModes;
        setTripQueryVariables({
          ...tripQueryVariables,
          modes: hasOtherModes ? updatedModes : undefined,
        });
        return;
      }

      // [Hanoi Phase 3] Tự động giữ/gán egressMode = Foot để sau khi đi Metro/Bus luôn đi bộ được tới đích
      const egressMode = tripQueryVariables.modes?.egressMode || StreetMode.Foot;

      if (selected.length === 1) {
        setTripQueryVariables({
          ...tripQueryVariables,
          modes: {
            ...tripQueryVariables.modes,
            accessMode: selected[0],
            accessModes: undefined,
            egressMode,
          },
        });
      } else {
        // [Hanoi Phase 3] Khi chọn >= 2 chế độ (vd: foot + motorbike_park), gửi accessModes để chạy Multi-Mode Union
        setTripQueryVariables({
          ...tripQueryVariables,
          modes: {
            ...tripQueryVariables.modes,
            accessMode: undefined,
            accessModes: selected,
            egressMode,
          },
        });
      }
    },
    [tripQueryVariables, setTripQueryVariables],
  );

  return (
    <MultiSelectDropdown
      idPrefix="accessSelect"
      label="Access"
      options={Object.values(StreetMode).map((mode) => ({
        id: mode,
        label: mode.toString(),
      }))}
      values={values}
      onChange={onChange}
    />
  );
}
