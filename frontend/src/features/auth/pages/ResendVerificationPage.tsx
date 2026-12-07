import { Alert, Button, Form, Input, Typography } from 'antd';
import { useEffect } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { Link } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { zodResolver } from '../../../shared/forms/zodResolver';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { useResendVerification } from '../api';
import {
  resendVerificationSchema,
  type ResendVerificationFormData,
  type ResendVerificationFormValues,
} from '../schemas';

/** The form that asks for a new link; the answer is the same whether or not the address is registered. */
export function ResendVerificationForm() {
  const resend = useResendVerification();
  const {
    control,
    handleSubmit,
    setFocus,
    formState: { errors },
  } = useForm<ResendVerificationFormValues, unknown, ResendVerificationFormData>({
    resolver: zodResolver(resendVerificationSchema),
    defaultValues: { email: '' },
  });

  const invalid = !!errors.email;
  useEffect(() => {
    if (invalid) setFocus('email');
  }, [invalid, errors, setFocus]);

  if (resend.isSuccess) {
    return (
      <div role="status">
        <Typography.Paragraph>
          If this address is waiting for verification, we have sent a new link. It may take a few minutes to arrive;
          look in your spam folder too.
        </Typography.Paragraph>
        <Link to="/login">Go to log in</Link>
      </div>
    );
  }

  const banner = resend.isError
    ? resend.error instanceof ApiError
      ? resend.error.message
      : errorMessage(undefined)
    : undefined;

  return (
    <>
      {banner && <Alert type="error" role="alert" showIcon title={banner} style={{ marginBottom: 16 }} />}
      <Form
        layout="vertical"
        noValidate
        onSubmitCapture={(e) => void handleSubmit((values) => resend.mutate(values))(e)}
      >
        <Controller
          name="email"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Email"
              htmlFor="resend-email"
              validateStatus={errors.email ? 'error' : ''}
              help={errors.email?.message}
            >
              <Input {...field} id="resend-email" type="email" autoComplete="email" aria-invalid={!!errors.email} />
            </Form.Item>
          )}
        />
        <Button type="primary" htmlType="submit" loading={resend.isPending} block>
          Send a new link
        </Button>
      </Form>
    </>
  );
}

export function ResendVerificationPage() {
  usePageTitle('Send a new verification link');
  return (
    <div style={{ maxWidth: 420, margin: '0 auto' }}>
      <Typography.Title level={2}>Send a new verification link</Typography.Title>
      <ResendVerificationForm />
    </div>
  );
}
