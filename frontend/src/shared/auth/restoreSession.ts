import { refreshAccessToken } from '../api/client';
import { useAuthStore } from './authStore';

/** Silent refresh at start: a valid cookie restores the session, a 401 or an outage leaves the guest state. */
export async function restoreSession(): Promise<void> {
  try {
    await refreshAccessToken();
  } catch {
    useAuthStore.getState().clear();
  } finally {
    useAuthStore.getState().markReady();
  }
}
