import { safeNext } from './safeNext';

const KEY = 'efz.oauthNext';

/**
 * The page a member wanted before logging in with a provider. The round trip through the provider leaves the SPA, so
 * the safe path waits in `sessionStorage` (a path only, never a token) until `/auth/complete` uses it.
 */
export function rememberNext(next: string | null): void {
  try {
    const safe = safeNext(next);
    if (safe === '/') sessionStorage.removeItem(KEY);
    else sessionStorage.setItem(KEY, safe);
  } catch {
    // Storage may be blocked; the login then ends on the home page.
  }
}

/** The kept path, checked again, or `/`. */
export function recallNext(): string {
  try {
    return safeNext(sessionStorage.getItem(KEY));
  } catch {
    return '/';
  }
}

export function forgetNext(): void {
  try {
    sessionStorage.removeItem(KEY);
  } catch {
    // Nothing to forget when storage is blocked.
  }
}
