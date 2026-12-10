import { create } from 'zustand';

interface MfaTicketState {
  /** The single-use ticket of the password step. In memory only: a reload loses it and the member logs in again. */
  ticket: string | null;
  set: (ticket: string) => void;
  clear: () => void;
}

export const useMfaTicketStore = create<MfaTicketState>((set) => ({
  ticket: null,
  set: (ticket) => set({ ticket }),
  clear: () => set({ ticket: null }),
}));
