import { Alert, Button, Form, Input, Typography } from 'antd';
import { useEffect } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { Link } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { zodResolver } from '../../../shared/forms/zodResolver';
import { useChangePassword } from '../api';
import { changePasswordSchema, type ChangePasswordFormData, type ChangePasswordFormValues } from '../schemas';

const EMPTY: ChangePasswordFormValues = { currentPassword: '', newPassword: '', confirm: '' };

/** The member types the current password and a new one twice; every other session ends, this one stays. */
export function ChangePasswordForm() {
  const change = useChangePassword();
  const {
    control,
    handleSubmit,
    reset,
    setError,
    setFocus,
    formState: { errors },
  } = useForm<ChangePasswordFormValues, unknown, ChangePasswordFormData>({
    resolver: zodResolver(changePasswordSchema),
    defaultValues: EMPTY,
  });

  const invalid = errors.currentPassword
    ? 'currentPassword'
    : errors.newPassword
      ? 'newPassword'
      : errors.confirm
        ? 'confirm'
        : undefined;
  useEffect(() => {
    if (invalid) setFocus(invalid);
  }, [invalid, errors, setFocus]);

  function submit(values: ChangePasswordFormData) {
    change.mutate(
      { currentPassword: values.currentPassword, newPassword: values.newPassword },
      {
        onSuccess: () => reset(EMPTY),
        onError: (error) => {
          if (!(error instanceof ApiError)) return;
          if (error.code === 'CURRENT_PASSWORD_INVALID') {
            setError('currentPassword', { message: errorMessage('CURRENT_PASSWORD_INVALID') });
          } else if (error.code === 'PASSWORD_TOO_WEAK') {
            setError('newPassword', { message: errorMessage('PASSWORD_TOO_WEAK') });
          }
        },
      },
    );
  }

  const error = change.error instanceof ApiError ? change.error : undefined;
  const noPassword = error?.code === 'PASSWORD_NOT_SET';
  const fieldCode = error?.code === 'CURRENT_PASSWORD_INVALID' || error?.code === 'PASSWORD_TOO_WEAK';
  const banner =
    change.isError && !fieldCode && !noPassword ? (error ? error.message : errorMessage(undefined)) : undefined;

  return (
    <section aria-labelledby="change-password-title">
      <Typography.Title level={4} id="change-password-title">
        Change password
      </Typography.Title>
      {change.isSuccess && (
        <Alert
          type="success"
          role="status"
          showIcon
          title="Your password is changed. Your other sessions were logged out."
          style={{ marginBottom: 16 }}
        />
      )}
      {noPassword && (
        <Alert
          type="info"
          role="alert"
          showIcon
          title="Your account has no password yet."
          description={<Link to="/forgot-password">Set a password</Link>}
          style={{ marginBottom: 16 }}
        />
      )}
      {banner && <Alert type="error" role="alert" showIcon title={banner} style={{ marginBottom: 16 }} />}
      <Form
        layout="vertical"
        noValidate
        style={{ maxWidth: 420 }}
        onSubmitCapture={(e) => void handleSubmit(submit)(e)}
      >
        <Controller
          name="currentPassword"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Current password"
              htmlFor="change-password-current"
              validateStatus={errors.currentPassword ? 'error' : ''}
              help={errors.currentPassword?.message}
            >
              <Input.Password
                {...field}
                id="change-password-current"
                autoComplete="current-password"
                aria-invalid={!!errors.currentPassword}
              />
            </Form.Item>
          )}
        />
        <Controller
          name="newPassword"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="New password"
              htmlFor="change-password-new"
              extra="At least 10 characters."
              validateStatus={errors.newPassword ? 'error' : ''}
              help={errors.newPassword?.message}
            >
              <Input.Password
                {...field}
                id="change-password-new"
                autoComplete="new-password"
                aria-invalid={!!errors.newPassword}
              />
            </Form.Item>
          )}
        />
        <Controller
          name="confirm"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Type the new password again"
              htmlFor="change-password-confirm"
              validateStatus={errors.confirm ? 'error' : ''}
              help={errors.confirm?.message}
            >
              <Input.Password
                {...field}
                id="change-password-confirm"
                autoComplete="new-password"
                aria-invalid={!!errors.confirm}
              />
            </Form.Item>
          )}
        />
        <Button type="primary" htmlType="submit" loading={change.isPending}>
          Change password
        </Button>
      </Form>
    </section>
  );
}
