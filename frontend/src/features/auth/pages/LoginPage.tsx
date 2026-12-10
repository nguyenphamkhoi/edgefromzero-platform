import { Alert, Button, Form, Input, Typography } from 'antd';
import { useEffect, useRef } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { Link, useLocation, useNavigate, useSearchParams } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { useAuthStore } from '../../../shared/auth/authStore';
import { zodResolver } from '../../../shared/forms/zodResolver';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { useLogin } from '../api';
import { OAuthButtons } from '../components/OAuthButtons';
import { useMfaTicketStore } from '../mfaTicketStore';
import { safeNext } from '../safeNext';
import { loginSchema, type LoginFormData, type LoginFormValues } from '../schemas';

/** The due date that the deletion request (IDN-13) hands over in the router state, if it is a valid date. */
function deletionNoticeOf(state: unknown): string | undefined {
  const due = (state as { deletionDueAt?: unknown } | null)?.deletionDueAt;
  if (typeof due !== 'string' || Number.isNaN(new Date(due).getTime())) return undefined;
  return `Your account will be deleted on ${new Date(due).toLocaleString('en-GB', { dateStyle: 'long', timeStyle: 'short' })}. Log in before then to cancel.`;
}

export function LoginPage() {
  usePageTitle('Log in');
  const login = useLogin();
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const deletionNotice = deletionNoticeOf(useLocation().state);
  const bannerRef = useRef<HTMLDivElement>(null);
  const {
    control,
    handleSubmit,
    setFocus,
    formState: { errors },
  } = useForm<LoginFormValues, unknown, LoginFormData>({
    resolver: zodResolver(loginSchema),
    defaultValues: { email: '', password: '' },
  });

  const invalid = errors.email ? 'email' : errors.password ? 'password' : undefined;
  useEffect(() => {
    if (invalid) setFocus(invalid);
  }, [invalid, errors, setFocus]);

  useEffect(() => {
    if (login.isError) bannerRef.current?.focus();
  }, [login.isError, login.failureCount, login.submittedAt]);

  function submit(values: LoginFormData) {
    login.mutate(values, {
      onSuccess: (response) => {
        if (response.accessToken) {
          void navigate(safeNext(params.get('next')), { replace: true });
        } else if (response.mfaRequired && response.mfaTicket) {
          useMfaTicketStore.getState().set(response.mfaTicket);
          const next = params.get('next');
          void navigate(next ? `/login/totp?next=${encodeURIComponent(next)}` : '/login/totp', { replace: true });
        }
      },
    });
  }

  const sessionEnded = useAuthStore((state) => state.sessionEnded);
  const banner = login.isError
    ? login.error instanceof ApiError
      ? login.error.message
      : errorMessage(undefined)
    : sessionEnded
      ? errorMessage('TOKEN_REUSED')
      : undefined;

  return (
    <div style={{ maxWidth: 420, margin: '0 auto' }}>
      <Typography.Title level={2}>Log in</Typography.Title>
      {deletionNotice && (
        <Alert type="info" role="status" showIcon title={deletionNotice} style={{ marginBottom: 16 }} />
      )}
      <div ref={bannerRef} tabIndex={-1} style={{ outline: 'none' }}>
        {banner && (
          <Alert
            type={sessionEnded && !login.isError ? 'info' : 'error'}
            role="alert"
            showIcon
            title={banner}
            style={{ marginBottom: 16 }}
          />
        )}
      </div>
      <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
        <Controller
          name="email"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Email"
              htmlFor="login-email"
              validateStatus={errors.email ? 'error' : ''}
              help={errors.email?.message}
            >
              <Input {...field} id="login-email" type="email" autoComplete="email" aria-invalid={!!errors.email} />
            </Form.Item>
          )}
        />
        <Controller
          name="password"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Password"
              htmlFor="login-password"
              validateStatus={errors.password ? 'error' : ''}
              help={errors.password?.message}
            >
              <Input.Password
                {...field}
                id="login-password"
                autoComplete="current-password"
                aria-invalid={!!errors.password}
              />
            </Form.Item>
          )}
        />
        <Button type="primary" htmlType="submit" loading={login.isPending} block>
          Log in
        </Button>
      </Form>
      <OAuthButtons />
      <Typography.Paragraph style={{ marginTop: 16 }}>
        No account yet? <Link to="/register">Register</Link>
        <br />
        <Link to="/forgot-password">Forgot password?</Link>
        <br />
        <Link to="/verify-email/resend">Send a new verification link</Link>
      </Typography.Paragraph>
    </div>
  );
}
