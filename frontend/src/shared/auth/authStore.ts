import { create } from 'zustand';

export interface AuthUser {
  id: string;
  handle: string;
  displayName: string;
  roles: string[];
  perms: string[];
  mfa: boolean;
}

interface AuthState {
  /** Held in memory only: never written to localStorage or sessionStorage. */
  accessToken: string | null;
  user: AuthUser | null;
  /** False until the silent session restore at start has finished (guards wait for it). */
  ready: boolean;
  /** True after the server ended the session (a stolen refresh token was replayed): the login page says so. */
  sessionEnded: boolean;
  setSession: (accessToken: string) => void;
  clear: () => void;
  endSession: () => void;
  markReady: () => void;
}

function strings(value: unknown): string[] {
  return Array.isArray(value) ? value.filter((v): v is string => typeof v === 'string') : [];
}

/** Reads the claims of an access token (ADR 0005); the signature is checked by the backend, never here. */
export function decodeUser(token: string): AuthUser | null {
  try {
    const part = token.split('.')[1];
    if (!part) return null;
    const base64 = part.replace(/-/g, '+').replace(/_/g, '/');
    const bytes = Uint8Array.from(atob(base64), (c) => c.charCodeAt(0));
    const claims = JSON.parse(new TextDecoder().decode(bytes)) as Record<string, unknown>;
    if (typeof claims.sub !== 'string') return null;
    return {
      id: claims.sub,
      handle: typeof claims.handle === 'string' ? claims.handle : '',
      displayName: typeof claims.displayName === 'string' ? claims.displayName : '',
      roles: strings(claims.roles),
      perms: strings(claims.perms),
      mfa: claims.mfa === true,
    };
  } catch {
    return null;
  }
}

export const useAuthStore = create<AuthState>()((set) => ({
  accessToken: null,
  user: null,
  ready: false,
  sessionEnded: false,
  setSession: (accessToken) => set({ accessToken, user: decodeUser(accessToken), sessionEnded: false }),
  clear: () => set({ accessToken: null, user: null }),
  endSession: () => set({ accessToken: null, user: null, sessionEnded: true }),
  markReady: () => set({ ready: true }),
}));

export function hasPerm(user: AuthUser | null, perm: string): boolean {
  return user?.perms.includes(perm) ?? false;
}
