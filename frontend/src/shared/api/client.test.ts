import axios, { AxiosError, type AxiosAdapter, type InternalAxiosRequestConfig } from 'axios';
import { useAuthStore } from '../auth/authStore';
import { fakeToken } from '../../test/fakeToken';
import { ApiError } from './ApiError';
import { apiClient, setMfaRequiredHandler, setSessionLostHandler } from './client';
import { GENERIC_ERROR_MESSAGE, UPDATING_MESSAGE, errorMessage } from './errorMessages';

function respond(config: InternalAxiosRequestConfig, status: number, data: unknown) {
  const response = { data, status, statusText: '', headers: {}, config };
  if (status >= 400) {
    return Promise.reject(new AxiosError('failed', String(status), config, null, response));
  }
  return Promise.resolve(response);
}

describe('apiClient', () => {
  const fresh = fakeToken({ sub: 'u1', perms: [] });
  const original = apiClient.defaults.adapter;

  beforeEach(() => {
    useAuthStore.setState({ accessToken: 'stale', user: null, ready: true });
  });

  afterEach(() => {
    apiClient.defaults.adapter = original;
    vi.restoreAllMocks();
  });

  it('refreshes once and retries each request when two concurrent requests get a 401', async () => {
    const seen: string[] = [];
    apiClient.defaults.adapter = ((config: InternalAxiosRequestConfig) => {
      const auth = String(config.headers.get('Authorization'));
      seen.push(`${config.url} ${auth}`);
      return auth === `Bearer ${fresh}` ? respond(config, 200, { ok: true }) : respond(config, 401, {});
    }) as AxiosAdapter;
    const refresh = vi
      .spyOn(axios, 'post')
      .mockImplementation(
        () => new Promise((resolve) => setTimeout(() => resolve({ data: { accessToken: fresh } }), 10)),
      );

    const [a, b] = await Promise.all([apiClient.get('/api/v1/a'), apiClient.get('/api/v1/b')]);

    expect(a.data).toEqual({ ok: true });
    expect(b.data).toEqual({ ok: true });
    expect(refresh).toHaveBeenCalledTimes(1);
    expect(refresh).toHaveBeenCalledWith('/api/v1/auth/refresh', undefined, { withCredentials: true });
    expect(seen.filter((s) => s.endsWith(`Bearer ${fresh}`))).toHaveLength(2);
    expect(useAuthStore.getState().accessToken).toBe(fresh);
  });

  it('clears the session and goes to login when the refresh fails', async () => {
    apiClient.defaults.adapter = ((config: InternalAxiosRequestConfig) => respond(config, 401, {})) as AxiosAdapter;
    vi.spyOn(axios, 'post').mockRejectedValue(new Error('401'));
    const lost = vi.fn();
    setSessionLostHandler(lost);

    await expect(apiClient.get('/api/v1/a')).rejects.toBeInstanceOf(ApiError);

    expect(lost).toHaveBeenCalledTimes(1);
    expect(useAuthStore.getState().accessToken).toBeNull();
  });

  it('does not refresh or leave the page when an anonymous public request gets a 401', async () => {
    useAuthStore.setState({ accessToken: null, user: null, ready: true });
    apiClient.defaults.adapter = ((config: InternalAxiosRequestConfig) => respond(config, 401, {})) as AxiosAdapter;
    const refresh = vi.spyOn(axios, 'post');
    const lost = vi.fn();
    setSessionLostHandler(lost);

    await expect(apiClient.get('/api/v1/public/auth/providers')).rejects.toBeInstanceOf(ApiError);

    expect(refresh).not.toHaveBeenCalled();
    expect(lost).not.toHaveBeenCalled();
  });

  it('maps the ProblemDetail code to an ApiError with an English message', async () => {
    apiClient.defaults.adapter = ((config: InternalAxiosRequestConfig) =>
      respond(config, 400, { code: 'VALIDATION_FAILED', trace: 'java.lang.Stack' })) as AxiosAdapter;

    const error = await apiClient.post('/api/v1/x').catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ApiError);
    expect((error as ApiError).code).toBe('VALIDATION_FAILED');
    expect((error as ApiError).status).toBe(400);
    expect((error as ApiError).message).toBe(errorMessage('VALIDATION_FAILED'));
  });

  it.each([502, 503, 504])(
    'gives the site-is-being-updated message and keeps the status when the proxy answers %i',
    async (status) => {
      apiClient.defaults.adapter = ((config: InternalAxiosRequestConfig) =>
        respond(config, status, '<html>Bad Gateway</html>')) as AxiosAdapter;

      const error = await apiClient.get('/api/v1/public/posts').catch((e: unknown) => e);

      expect(error).toBeInstanceOf(ApiError);
      expect((error as ApiError).status).toBe(status);
      expect((error as ApiError).message).toBe('The site is being updated, try again in a minute.');
      expect((error as ApiError).message).toBe(UPDATING_MESSAGE);
    },
  );

  it('gives the generic message when the code is unknown', async () => {
    apiClient.defaults.adapter = ((config: InternalAxiosRequestConfig) =>
      respond(config, 500, { code: 'SOMETHING_NEW', detail: 'at com.edgefromzero.Foo' })) as AxiosAdapter;

    const error = (await apiClient.get('/api/v1/x').catch((e: unknown) => e)) as ApiError;

    expect(error.message).toBe(GENERIC_ERROR_MESSAGE);
  });

  it('keeps the server detail beside the mapped message when the ProblemDetail has one', async () => {
    apiClient.defaults.adapter = ((config: InternalAxiosRequestConfig) =>
      respond(config, 400, { code: 'TEMPLATE_INVALID', detail: 'th:utext is not allowed' })) as AxiosAdapter;

    const error = (await apiClient.post('/api/v1/x').catch((e: unknown) => e)) as ApiError;

    expect(error.message).toBe(errorMessage('TEMPLATE_INVALID'));
    expect(error.detail).toBe('th:utext is not allowed');
  });

  it('calls the MFA handler and maps the code when a staff token without the second factor gets 403 MFA_REQUIRED', async () => {
    apiClient.defaults.adapter = ((config: InternalAxiosRequestConfig) =>
      respond(config, 403, { code: 'MFA_REQUIRED' })) as AxiosAdapter;
    const handler = vi.fn();
    setMfaRequiredHandler(handler);

    const failure = await apiClient.get('/api/v1/admin/audit').catch((error: unknown) => error);

    expect(failure).toBeInstanceOf(ApiError);
    expect((failure as ApiError).message).toBe('Set up two-factor authentication to continue.');
    expect(handler).toHaveBeenCalledTimes(1);
    setMfaRequiredHandler(() => undefined);
  });
});
