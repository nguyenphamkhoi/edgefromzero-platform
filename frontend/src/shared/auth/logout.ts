import { apiClient } from '../api/client';
import { useAuthStore } from './authStore';

/** Drops the token at once, then asks the server to revoke the session (IDN-05); a failure there changes nothing here. */
export async function logout(): Promise<void> {
  useAuthStore.getState().clear();
  try {
    await apiClient.post('/api/v1/auth/logout');
  } catch {
    // The token is already gone; the server revokes the session when the cookie is next used or expires.
  }
}
