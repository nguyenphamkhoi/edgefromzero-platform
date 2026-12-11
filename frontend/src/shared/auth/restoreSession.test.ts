import axios, { AxiosError, type InternalAxiosRequestConfig } from 'axios';
import { fakeToken } from '../../test/fakeToken';
import { restoreSession } from './restoreSession';
import { useAuthStore } from './authStore';

function refused(status: number, data: unknown) {
  const config = { headers: {} } as InternalAxiosRequestConfig;
  return new AxiosError('failed', String(status), config, null, {
    data,
    status,
    statusText: '',
    headers: {},
    config,
  });
}

describe('restoreSession', () => {
  beforeEach(() => {
    useAuthStore.setState({ accessToken: null, user: null, ready: false, sessionEnded: false });
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('stores the new access token and becomes ready when the cookie is valid', async () => {
    const token = fakeToken({ sub: 'u1', perms: [] });
    const post = vi.spyOn(axios, 'post').mockResolvedValue({ data: { accessToken: token, expiresIn: 900 } });

    await restoreSession();

    expect(post).toHaveBeenCalledWith('/api/v1/auth/refresh', undefined, { withCredentials: true });
    const state = useAuthStore.getState();
    expect(state.accessToken).toBe(token);
    expect(state.user?.id).toBe('u1');
    expect(state.ready).toBe(true);
  });

  it('stays a guest and becomes ready when the refresh is refused', async () => {
    vi.spyOn(axios, 'post').mockRejectedValue(refused(401, { code: 'REFRESH_TOKEN_INVALID' }));

    await restoreSession();

    const state = useAuthStore.getState();
    expect(state.accessToken).toBeNull();
    expect(state.sessionEnded).toBe(false);
    expect(state.ready).toBe(true);
  });

  it('marks the session as ended when the refresh token was reused', async () => {
    vi.spyOn(axios, 'post').mockRejectedValue(refused(401, { code: 'TOKEN_REUSED' }));

    await restoreSession();

    const state = useAuthStore.getState();
    expect(state.accessToken).toBeNull();
    expect(state.sessionEnded).toBe(true);
    expect(state.ready).toBe(true);
  });

  it('stays a guest and becomes ready when the server cannot be reached', async () => {
    vi.spyOn(axios, 'post').mockRejectedValue(new Error('Network Error'));

    await restoreSession();

    expect(useAuthStore.getState().accessToken).toBeNull();
    expect(useAuthStore.getState().ready).toBe(true);
  });

  it('shares one request when two callers restore at the same time', async () => {
    const token = fakeToken({ sub: 'u1', perms: [] });
    const post = vi.spyOn(axios, 'post').mockResolvedValue({ data: { accessToken: token, expiresIn: 900 } });

    await Promise.all([restoreSession(), restoreSession()]);

    expect(post).toHaveBeenCalledTimes(1);
  });
});
