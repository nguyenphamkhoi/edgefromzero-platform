import axios, { AxiosError, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios';
import { useAuthStore } from '../auth/authStore';
import { ApiError, type FieldError } from './ApiError';
import { UPDATING_MESSAGE, errorMessage } from './errorMessages';

const REFRESH_URL = '/api/v1/auth/refresh';

/** An array parameter repeats its name (`accountId=a&accountId=b`), as Spring binds a `List` (JRN-10). */
export const apiClient = axios.create({ baseURL: '', paramsSerializer: { indexes: null } });

/** What happens when a refresh fails after a request had a 401: the default sends the browser to the login page. */
let onSessionLost = (): void => {
  const next = encodeURIComponent(window.location.pathname + window.location.search);
  window.location.assign(`/login?next=${next}`);
};

export function setSessionLostHandler(handler: () => void): void {
  onSessionLost = handler;
}

/** A `403 MFA_REQUIRED` means the staff account has no second factor yet: the default goes to the setup page. */
let onMfaRequired = (): void => {
  if (window.location.pathname !== '/account/totp-setup') window.location.assign('/account/totp-setup');
};

export function setMfaRequiredHandler(handler: () => void): void {
  onMfaRequired = handler;
}

let refreshing: Promise<string> | null = null;

/** Exchanges the HttpOnly refresh cookie for a new access token; concurrent callers share one request. */
export function refreshAccessToken(): Promise<string> {
  refreshing ??= axios
    .post<{ accessToken: string }>(REFRESH_URL, undefined, { withCredentials: true })
    .then((response) => {
      useAuthStore.getState().setSession(response.data.accessToken);
      return response.data.accessToken;
    })
    .catch((error: unknown) => {
      const data = error instanceof AxiosError ? (error.response?.data as { code?: unknown } | undefined) : undefined;
      if (data?.code === 'TOKEN_REUSED') useAuthStore.getState().endSession();
      throw error;
    })
    .finally(() => {
      refreshing = null;
    });
  return refreshing;
}

type RetryableConfig = InternalAxiosRequestConfig & { _retried?: boolean };

apiClient.interceptors.request.use((config) => {
  const token = useAuthStore.getState().accessToken;
  if (token) config.headers.set('Authorization', `Bearer ${token}`);
  return config;
});

function toApiError(error: AxiosError): ApiError {
  const data = error.response?.data as { code?: unknown; errors?: unknown; detail?: unknown } | undefined;
  const code = typeof data?.code === 'string' ? data.code : '';
  const fieldErrors = Array.isArray(data?.errors)
    ? (data.errors as Partial<FieldError>[]).filter(
        (e): e is FieldError => typeof e?.field === 'string' && typeof e.message === 'string',
      )
    : [];
  const header = Number(error.response?.headers?.['retry-after']);
  const retryAfter = Number.isFinite(header) && header > 0 ? header : undefined;
  const detail = typeof data?.detail === 'string' ? data.detail : undefined;
  const status = error.response?.status ?? 0;
  // The proxy answers 502-504 without a problem document while the app is down; one message for all three.
  const proxyDown = !code && status >= 502 && status <= 504;
  return new ApiError(
    status,
    code,
    proxyDown ? UPDATING_MESSAGE : errorMessage(code, retryAfter),
    fieldErrors,
    retryAfter,
    detail,
  );
}

apiClient.interceptors.response.use(
  (response: AxiosResponse) => response,
  async (error: unknown) => {
    if (!(error instanceof AxiosError)) throw error;
    const config = error.config as RetryableConfig | undefined;
    const isAuthCall = config?.url?.startsWith('/api/v1/auth/') ?? false;
    // A public endpoint asked without a token has nothing to refresh: its 401 (a stub, a proxy) must not send a guest
    // page, the login page included, to the login page again.
    const isAnonymousPublicCall =
      (config?.url?.startsWith('/api/v1/public/') ?? false) && !config?.headers.has('Authorization');
    if (error.response?.status === 401 && config && !config._retried && !isAuthCall && !isAnonymousPublicCall) {
      config._retried = true;
      try {
        await refreshAccessToken();
      } catch {
        useAuthStore.getState().clear();
        onSessionLost();
        throw toApiError(error);
      }
      return apiClient.request(config);
    }
    const problem = toApiError(error);
    if (problem.status === 403 && problem.code === 'MFA_REQUIRED') onMfaRequired();
    throw problem;
  },
);
