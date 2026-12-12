import { Alert, Button, Form, Input, Typography } from 'antd';
import { useEffect, useRef, useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { zodResolver } from '../../../shared/forms/zodResolver';
import { useAuthStore } from '../../../shared/auth/authStore';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { useLoginTotp } from '../api';
import { useMfaTicketStore } from '../mfaTicketStore';
import { safeNext } from '../safeNext';
import { recoveryCodeSchema, totpCodeSchema, type CodeFormData, type CodeFormValues } from '../schemas';

/** The second step of a login (IDN-09): a code from the authenticator app, or a recovery code. */
export function LoginTotpPage() {
  usePageTitle('Two-factor authentication');
  const ticket = useMfaTicketStore((s) => s.ticket);
  const signedIn = useAuthStore((s) => s.accessToken !== null);
  const [recovery, setRecovery] = useState(false);
  const [finished, setFinished] = useState(false);
  const mutation = useLoginTotp();
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const bannerRef = useRef<HTMLDivElement>(null);
  const {
    control,
    handleSubmit,
    reset,
    setFocus,
    formState: { errors },
  } = useForm<CodeFormValues, unknown, CodeFormData>({
    resolver: zodResolver(recovery ? recoveryCodeSchema : totpCodeSchema),
    defaultValues: { code: '' },
  });

  useEffect(() => {
    if (errors.code) setFocus('code');
  }, [errors, setFocus]);

  useEffect(() => {
    if (mutation.isError) bannerRef.current?.focus();
  }, [mutation.isError, mutation.failureCount, mutation.submittedAt]);

  // Signed in without a ticket: the code was accepted (the page may have been mounted again since), so go on to next.
  if (!ticket && !finished) return <Navigate to={signedIn ? safeNext(params.get('next')) : '/login'} replace />;

  function submit(values: CodeFormData) {
    if (!ticket) return;
    mutation.mutate(
      { mfaTicket: ticket, code: values.code },
      {
        onSuccess: () => {
          setFinished(true);
          useMfaTicketStore.getState().clear();
          void navigate(safeNext(params.get('next')), { replace: true });
        },
      },
    );
  }

  function toggle() {
    setRecovery((value) => !value);
    reset({ code: '' });
    mutation.reset();
  }

  const error = mutation.error instanceof ApiError ? mutation.error : undefined;
  const ticketLost = error?.code === 'MFA_TICKET_INVALID';
  const banner = mutation.isError ? (error ? error.message : errorMessage(undefined)) : undefined;

  return (
    <div style={{ maxWidth: 420, margin: '0 auto' }}>
      <Typography.Title level={2}>Two-factor authentication</Typography.Title>
      <Typography.Paragraph>
        {recovery
          ? 'Enter one of your recovery codes. Each code works once.'
          : 'Open your authenticator app and enter the current code.'}
      </Typography.Paragraph>
      <div ref={bannerRef} tabIndex={-1} style={{ outline: 'none' }}>
        {banner && <Alert type="error" role="alert" showIcon title={banner} style={{ marginBottom: 16 }} />}
      </div>
      <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
        <Controller
          name="code"
          control={control}
          render={({ field }) => (
            <Form.Item
              label={recovery ? 'Recovery code' : 'Code'}
              htmlFor="login-totp-code"
              validateStatus={errors.code ? 'error' : ''}
              help={errors.code?.message}
            >
              <Input
                {...field}
                id="login-totp-code"
                autoComplete="one-time-code"
                inputMode={recovery ? 'text' : 'numeric'}
                aria-invalid={!!errors.code}
              />
            </Form.Item>
          )}
        />
        <Button type="primary" htmlType="submit" loading={mutation.isPending} disabled={ticketLost} block>
          Verify
        </Button>
      </Form>
      <Typography.Paragraph style={{ marginTop: 16 }}>
        <Button type="link" onClick={toggle} style={{ padding: 0 }}>
          {recovery ? 'Use a code from the app' : 'Use a recovery code'}
        </Button>
        <br />
        <Link to="/login" onClick={() => useMfaTicketStore.getState().clear()}>
          Back to log in
        </Link>
      </Typography.Paragraph>
    </div>
  );
}
