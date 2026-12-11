import { apiClient } from '../api/client';
import { queryClient } from '../api/queryClient';
import { useAuthStore } from './authStore';

/** Forgets the member in this tab: the access token and every cached answer. */
export function forgetSession(): void {
  useAuthStore.getState().clear();
  queryClient.clear();
}

/**
 * Drops the token at once, then asks the server to revoke this browser's session and clear the cookie (IDN-05,
 * `POST /api/v1/auth/logout`, always 204); a failure there changes nothing here.
 */
export async function logout(): Promise<void> {
  forgetSession();
  try {
    await apiClient.post('/api/v1/auth/logout', undefined, { withCredentials: true });
  } catch {
    // The token is already gone; the server revokes the session when the cookie is next used or expires.
  }
}
