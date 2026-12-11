import { useEffect, useRef } from 'react';
import { create } from 'zustand';
import type { ChartReadingFields } from './types';

/** Fills the open form's empty fields from a reading and answers how many it filled. */
export type ApplyReading = (fields: ChartReadingFields) => number;

interface ReadingTarget {
  tradeId: string;
  key: symbol;
  apply: ApplyReading;
}

interface ReadingTargetState {
  /** The trade form that is open, if any: the screenshots of its Trade offer "Read from image" (JRN-07). */
  target: ReadingTarget | null;
  register: (target: ReadingTarget) => void;
  unregister: (key: symbol) => void;
}

export const useReadingTargetStore = create<ReadingTargetState>((set) => ({
  target: null,
  register: (target) => set({ target }),
  unregister: (key) => set((state) => (state.target?.key === key ? { target: null } : state)),
}));

/** While the calling form is mounted, readings of the Trade `tradeId`'s screenshots go to `apply` (the latest one). */
export function useRegisterReadingTarget(tradeId: string | undefined, apply: ApplyReading) {
  const latest = useRef(apply);
  useEffect(() => {
    latest.current = apply;
  });
  useEffect(() => {
    if (!tradeId) return undefined;
    const key = Symbol(tradeId);
    const { register, unregister } = useReadingTargetStore.getState();
    register({ tradeId, key, apply: (fields) => latest.current(fields) });
    return () => unregister(key);
  }, [tradeId]);
}

/** The open form a reading of the Trade's screenshots fills, or null when no form of it is open. */
export function useReadingTarget(tradeId: string): ApplyReading | null {
  return useReadingTargetStore((state) => (state.target?.tradeId === tradeId ? state.target.apply : null));
}
