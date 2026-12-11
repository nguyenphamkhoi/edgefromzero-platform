import { apiClient } from '../api/client';
import { queryClient } from '../api/queryClient';
import { fakeToken } from '../../test/fakeToken';
import { logout } from './logout';
import { useAuthStore } from './authStore';

afterEach(() => vi.restoreAllMocks());

describe('logout', () => {
  beforeEach(() => {
    useAuthStore.getState().setSession(fakeToken({ sub: 'u1' }));
    queryClient.setQueryData(['profile'], { handle: 'bob' });
  });

  it('drops the token, empties the query cache and calls the endpoint with the cookie', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ status: 204 });

    await logout();

    expect(useAuthStore.getState().accessToken).toBeNull();
    expect(queryClient.getQueryData(['profile'])).toBeUndefined();
    expect(post).toHaveBeenCalledWith('/api/v1/auth/logout', undefined, { withCredentials: true });
  });

  it('still ends the local session when the server cannot be reached', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(new Error('Network Error'));

    await expect(logout()).resolves.toBeUndefined();

    expect(useAuthStore.getState().user).toBeNull();
  });
});
