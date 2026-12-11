import { Alert, Button, Form, Input, Typography } from 'antd';
import { useEffect, useRef } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { Link } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { zodResolver } from '../../../shared/forms/zodResolver';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { useSiteInfo } from '../../site/api';
import { useRegister } from '../api';
import { OAuthButtons } from '../components/OAuthButtons';
import { registerSchema, type RegisterFormData, type RegisterFormValues } from '../schemas';

type Field = keyof RegisterFormValues;

const FIELDS: readonly Field[] = ['email', 'displayName', 'handle', 'password'];

/** Server codes shown on the field they are about. */
const FIELD_BY_CODE: Record<string, Field> = {
  HANDLE_INVALID: 'handle',
  HANDLE_RESERVED: 'handle',
  HANDLE_TAKEN: 'handle',
  PASSWORD_TOO_WEAK: 'password',
};

export function RegisterPage() {
  usePageTitle('Register');
  const register = useRegister();
  const { data: site } = useSiteInfo();
  // `website` is the honeypot: a hidden field a person leaves empty. It stays outside the form state; a bot that fills
  // it is sent as it is and the server drops the request.
  const honeypot = useRef<HTMLInputElement>(null);
  const {
    control,
    handleSubmit,
    setError,
    setFocus,
    formState: { errors },
  } = useForm<RegisterFormValues, unknown, RegisterFormData>({
    resolver: zodResolver(registerSchema),
    defaultValues: { email: '', password: '', displayName: '', handle: '' },
  });

  const firstInvalid = FIELDS.find((f) => errors[f]);
  useEffect(() => {
    if (firstInvalid) setFocus(firstInvalid);
  }, [firstInvalid, errors, setFocus]);

  function onSubmit(values: RegisterFormData) {
    const website = honeypot.current?.value;
    register.mutate(
      { ...values, ...(website ? { website } : {}) },
      {
        onError: (error) => {
          if (!(error instanceof ApiError)) return;
          const field = FIELD_BY_CODE[error.code];
          if (field) setError(field, { message: error.message });
          for (const e of error.fieldErrors) {
            if (FIELDS.includes(e.field as Field)) setError(e.field as Field, { message: e.message });
          }
        },
      },
    );
  }

  if (register.isSuccess) {
    return (
      <div role="status" style={{ maxWidth: 420, margin: '0 auto' }}>
        <Typography.Title level={2}>Check your email</Typography.Title>
        <Typography.Paragraph>
          If this address can be used, we have sent you a message with the next step. It may take a few minutes to
          arrive; look in your spam folder too.
        </Typography.Paragraph>
        <Link to="/login">Go to log in</Link>
      </div>
    );
  }

  const error = register.error instanceof ApiError ? register.error : undefined;

  // ADM-05: closed by the site settings, or refused by the server (the settings changed after the page loaded). While the
  // site data loads, or when it cannot be read, the form shows; the server is the real check.
  if (site?.registrationOpen === false || error?.code === 'REGISTRATION_CLOSED') {
    return (
      <div style={{ maxWidth: 420, margin: '0 auto' }}>
        <Typography.Title level={2}>Register</Typography.Title>
        <Alert
          type="info"
          role="status"
          showIcon
          title="Registration is closed"
          description={errorMessage('REGISTRATION_CLOSED')}
          style={{ marginBottom: 16 }}
        />
        <Link to="/login">Go to log in</Link>
      </div>
    );
  }

  const onField = error !== undefined && (FIELD_BY_CODE[error.code] !== undefined || error.fieldErrors.length > 0);
  const banner = register.isError && !onField ? (error ? error.message : errorMessage(undefined)) : undefined;

  const field = (name: Field, label: string, input: (props: object) => React.ReactNode, extra?: string) => (
    <Controller
      name={name}
      control={control}
      render={({ field: f }) => (
        <Form.Item
          label={label}
          htmlFor={`register-${name}`}
          extra={extra}
          validateStatus={errors[name] ? 'error' : ''}
          help={errors[name]?.message}
        >
          {input({ ...f, id: `register-${name}`, 'aria-invalid': !!errors[name] })}
        </Form.Item>
      )}
    />
  );

  return (
    <div style={{ maxWidth: 420, margin: '0 auto' }}>
      <Typography.Title level={2}>Register</Typography.Title>
      {banner && <Alert type="error" role="alert" showIcon title={banner} style={{ marginBottom: 16 }} />}
      <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(onSubmit)(e)}>
        {field('email', 'Email', (p) => (
          <Input {...p} type="email" autoComplete="email" />
        ))}
        {field('displayName', 'Display name', (p) => (
          <Input {...p} autoComplete="name" />
        ))}
        {field(
          'handle',
          'Handle',
          (p) => (
            <Input {...p} autoComplete="username" autoCapitalize="none" spellCheck={false} />
          ),
          '3 to 20 lowercase letters, digits or underscores.',
        )}
        {field(
          'password',
          'Password',
          (p) => (
            <Input.Password {...p} autoComplete="new-password" />
          ),
          'At least 10 characters.',
        )}
        <div
          aria-hidden="true"
          data-testid="honeypot"
          style={{ position: 'absolute', left: -10000, width: 1, height: 1, overflow: 'hidden' }}
        >
          <input ref={honeypot} name="website" type="text" tabIndex={-1} autoComplete="off" defaultValue="" />
        </div>
        <Button type="primary" htmlType="submit" loading={register.isPending} block>
          Create account
        </Button>
      </Form>
      <OAuthButtons />
    </div>
  );
}
