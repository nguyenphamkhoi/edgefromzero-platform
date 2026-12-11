import { Alert, Button, Form, Input, Typography } from 'antd';
import { useEffect, useRef } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { Link, useLocation } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { zodResolver } from '../../../shared/forms/zodResolver';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { useAcceptInvitation, useResetPassword } from '../api';
import { setPasswordSchema, type SetPasswordFormData, type SetPasswordFormValues } from '../schemas';
import { tokenFromHash } from '../tokenFromHash';

type Mode = 'reset' | 'invitation';

const TEXT: Record<Mode, { title: string; submit: string; done: string; again: { to: string; label: string } }> = {
  reset: {
    title: 'Set a new password',
    submit: 'Change password',
    done: 'Your password is changed and you are logged out everywhere. Log in with the new password.',
    again: { to: '/forgot-password', label: 'Send me a new link' },
  },
  invitation: {
    title: 'Set your password',
    submit: 'Set password',
    done: 'Your password is set. Log in to continue.',
    again: { to: '/login', label: 'Go to log in' },
  },
};

/** The form of a reset link or an invitation link: the token comes from the fragment, the password is typed twice. */
function SetPasswordPage({ mode }: { mode: Mode }) {
  const text = TEXT[mode];
  usePageTitle(text.title);
  const { hash } = useLocation();
  const token = tokenFromHash(hash);
  const reset = useResetPassword();
  const accept = useAcceptInvitation();
  const mutation = mode === 'reset' ? reset : accept;
  const heading = useRef<HTMLHeadingElement>(null);
  const {
    control,
    handleSubmit,
    setError,
    setFocus,
    formState: { errors },
  } = useForm<SetPasswordFormValues, unknown, SetPasswordFormData>({
    resolver: zodResolver(setPasswordSchema),
    defaultValues: { password: '', confirm: '' },
  });

  const invalid = errors.password ? 'password' : errors.confirm ? 'confirm' : undefined;
  useEffect(() => {
    if (invalid) setFocus(invalid);
  }, [invalid, errors, setFocus]);

  const code = mutation.error instanceof ApiError ? mutation.error.code : undefined;
  const linkFailed = !token || code === 'TOKEN_INVALID';
  const done = mutation.isSuccess;
  useEffect(() => {
    if (linkFailed || done) heading.current?.focus();
  }, [linkFailed, done]);

  function submit(values: SetPasswordFormData) {
    const onError = (error: unknown) => {
      if (error instanceof ApiError && error.code === 'PASSWORD_TOO_WEAK') {
        setError('password', { message: errorMessage('PASSWORD_TOO_WEAK') });
      }
    };
    if (mode === 'reset') reset.mutate({ token, newPassword: values.password }, { onError });
    else accept.mutate({ token, password: values.password }, { onError });
  }

  if (done) {
    return (
      <div role="status" style={{ maxWidth: 420, margin: '0 auto' }}>
        <h2 ref={heading} tabIndex={-1}>
          Password saved
        </h2>
        <Typography.Paragraph>{text.done}</Typography.Paragraph>
        <Link to="/login">Go to log in</Link>
      </div>
    );
  }

  if (linkFailed) {
    return (
      <div style={{ maxWidth: 420, margin: '0 auto' }}>
        <h2 ref={heading} tabIndex={-1}>
          This link is invalid or expired
        </h2>
        <Alert type="error" role="alert" showIcon title={errorMessage('TOKEN_INVALID')} style={{ marginBottom: 16 }} />
        <Link to={text.again.to}>{text.again.label}</Link>
      </div>
    );
  }

  const banner =
    mutation.isError && code !== 'PASSWORD_TOO_WEAK'
      ? mutation.error instanceof ApiError
        ? mutation.error.message
        : errorMessage(undefined)
      : undefined;

  return (
    <div style={{ maxWidth: 420, margin: '0 auto' }}>
      <Typography.Title level={2}>{text.title}</Typography.Title>
      {banner && <Alert type="error" role="alert" showIcon title={banner} style={{ marginBottom: 16 }} />}
      <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
        <Controller
          name="password"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="New password"
              htmlFor="set-password"
              extra="At least 10 characters."
              validateStatus={errors.password ? 'error' : ''}
              help={errors.password?.message}
            >
              <Input.Password
                {...field}
                id="set-password"
                autoComplete="new-password"
                aria-invalid={!!errors.password}
              />
            </Form.Item>
          )}
        />
        <Controller
          name="confirm"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Type it again"
              htmlFor="set-password-confirm"
              validateStatus={errors.confirm ? 'error' : ''}
              help={errors.confirm?.message}
            >
              <Input.Password
                {...field}
                id="set-password-confirm"
                autoComplete="new-password"
                aria-invalid={!!errors.confirm}
              />
            </Form.Item>
          )}
        />
        <Button type="primary" htmlType="submit" loading={mutation.isPending} block>
          {text.submit}
        </Button>
      </Form>
    </div>
  );
}

export function ResetPasswordPage() {
  return <SetPasswordPage mode="reset" />;
}

export function AcceptInvitationPage() {
  return <SetPasswordPage mode="invitation" />;
}
