import { Alert, Button, Form, Input, Typography } from 'antd';
import { useEffect } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { Link } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { zodResolver } from '../../../shared/forms/zodResolver';
import { useRequestEmailChange } from '../api';
import { changeEmailSchema, type ChangeEmailFormData, type ChangeEmailFormValues } from '../schemas';

const EMPTY: ChangeEmailFormValues = { newEmail: '', currentPassword: '' };

/** The address changes only after the link sent to the new one is opened; the old address gets a notice. */
export function ChangeEmailForm() {
  const change = useRequestEmailChange();
  const {
    control,
    handleSubmit,
    reset,
    setError,
    setFocus,
    formState: { errors },
  } = useForm<ChangeEmailFormValues, unknown, ChangeEmailFormData>({
    resolver: zodResolver(changeEmailSchema),
    defaultValues: EMPTY,
  });

  const invalid = errors.newEmail ? 'newEmail' : errors.currentPassword ? 'currentPassword' : undefined;
  useEffect(() => {
    if (invalid) setFocus(invalid);
  }, [invalid, errors, setFocus]);

  function submit(values: ChangeEmailFormData) {
    change.mutate(values, {
      onSuccess: () => reset(EMPTY),
      onError: (error) => {
        if (!(error instanceof ApiError)) return;
        if (error.code === 'CURRENT_PASSWORD_INVALID') {
          setError('currentPassword', { message: errorMessage('CURRENT_PASSWORD_INVALID') });
        } else if (error.code === 'EMAIL_UNCHANGED') {
          setError('newEmail', { message: errorMessage('EMAIL_UNCHANGED') });
        }
      },
    });
  }

  const error = change.error instanceof ApiError ? change.error : undefined;
  const noPassword = error?.code === 'PASSWORD_NOT_SET';
  const fieldCode = error?.code === 'CURRENT_PASSWORD_INVALID' || error?.code === 'EMAIL_UNCHANGED';
  const banner =
    change.isError && !fieldCode && !noPassword ? (error ? error.message : errorMessage(undefined)) : undefined;

  return (
    <section aria-labelledby="change-email-title">
      <Typography.Title level={4} id="change-email-title">
        Change email
      </Typography.Title>
      {change.isSuccess && (
        <Alert
          type="success"
          role="status"
          showIcon
          title="Check your inbox."
          description="If the new address can be used, we sent it a link. Your email changes when you open that link, and we told your current address about the request."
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
          name="newEmail"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="New email address"
              htmlFor="change-email-new"
              validateStatus={errors.newEmail ? 'error' : ''}
              help={errors.newEmail?.message}
            >
              <Input
                {...field}
                id="change-email-new"
                type="email"
                autoComplete="email"
                aria-invalid={!!errors.newEmail}
              />
            </Form.Item>
          )}
        />
        <Controller
          name="currentPassword"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Current password"
              htmlFor="change-email-password"
              validateStatus={errors.currentPassword ? 'error' : ''}
              help={errors.currentPassword?.message}
            >
              <Input.Password
                {...field}
                id="change-email-password"
                autoComplete="current-password"
                aria-invalid={!!errors.currentPassword}
              />
            </Form.Item>
          )}
        />
        <Button type="primary" htmlType="submit" loading={change.isPending}>
          Send the link
        </Button>
      </Form>
    </section>
  );
}
