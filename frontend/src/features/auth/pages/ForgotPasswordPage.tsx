import { Alert, Button, Form, Input, Typography } from 'antd';
import { useEffect } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { Link } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { zodResolver } from '../../../shared/forms/zodResolver';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { useForgotPassword } from '../api';
import { forgotPasswordSchema, type ForgotPasswordFormData, type ForgotPasswordFormValues } from '../schemas';

/** Asks for a reset link; the answer is the same whether or not the address has an account. */
export function ForgotPasswordPage() {
  usePageTitle('Forgot your password');
  const forgot = useForgotPassword();
  const {
    control,
    handleSubmit,
    setFocus,
    formState: { errors },
  } = useForm<ForgotPasswordFormValues, unknown, ForgotPasswordFormData>({
    resolver: zodResolver(forgotPasswordSchema),
    defaultValues: { email: '' },
  });

  const invalid = !!errors.email;
  useEffect(() => {
    if (invalid) setFocus('email');
  }, [invalid, errors, setFocus]);

  if (forgot.isSuccess) {
    return (
      <div role="status" style={{ maxWidth: 420, margin: '0 auto' }}>
        <Typography.Title level={2}>Check your email</Typography.Title>
        <Typography.Paragraph>
          If an account exists, we sent a link to set a new password. It is valid for 30 minutes. It may take a few
          minutes to arrive; look in your spam folder too.
        </Typography.Paragraph>
        <Link to="/login">Back to log in</Link>
      </div>
    );
  }

  const banner = forgot.isError
    ? forgot.error instanceof ApiError
      ? forgot.error.message
      : errorMessage(undefined)
    : undefined;

  return (
    <div style={{ maxWidth: 420, margin: '0 auto' }}>
      <Typography.Title level={2}>Forgot your password</Typography.Title>
      <Typography.Paragraph>
        Enter your email address and we will send you a link to set a new password.
      </Typography.Paragraph>
      {banner && <Alert type="error" role="alert" showIcon title={banner} style={{ marginBottom: 16 }} />}
      <Form
        layout="vertical"
        noValidate
        onSubmitCapture={(e) => void handleSubmit((values) => forgot.mutate(values))(e)}
      >
        <Controller
          name="email"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Email"
              htmlFor="forgot-email"
              validateStatus={errors.email ? 'error' : ''}
              help={errors.email?.message}
            >
              <Input {...field} id="forgot-email" type="email" autoComplete="email" aria-invalid={!!errors.email} />
            </Form.Item>
          )}
        />
        <Button type="primary" htmlType="submit" loading={forgot.isPending} block>
          Send the link
        </Button>
      </Form>
    </div>
  );
}
