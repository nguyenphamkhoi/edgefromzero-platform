import { useCallback, useState } from 'react';
import type { ReadingFill } from './reading';
import type { ChartReadValue } from './types';

export interface ReadMarks<F extends string> {
  /** The fields filled from an image and not confirmed yet, with the value read. */
  marks: Partial<Record<F, ChartReadValue>>;
  /** How many marks wait for a confirmation; the form is not saved while any does. */
  unconfirmed: number;
  add: (fills: readonly ReadingFill<F>[]) => void;
  /** The member confirmed the field, with its Confirm button or by editing it. */
  confirm: (field: F) => void;
}

/** ADR 0019: each field a reading filled stays marked until the member confirms or edits it. */
export function useReadMarks<F extends string>(): ReadMarks<F> {
  const [marks, setMarks] = useState<Partial<Record<F, ChartReadValue>>>({});
  const add = useCallback((fills: readonly ReadingFill<F>[]) => {
    if (fills.length === 0) return;
    setMarks((current) => {
      const next = { ...current };
      for (const fill of fills) next[fill.field] = fill.read;
      return next;
    });
  }, []);
  const confirm = useCallback((field: F) => {
    setMarks((current) => {
      if (!(field in current)) return current;
      return Object.fromEntries(Object.entries(current).filter(([name]) => name !== field)) as Partial<
        Record<F, ChartReadValue>
      >;
    });
  }, []);
  return { marks, unconfirmed: Object.keys(marks).length, add, confirm };
}
