import { Alert, Button, Form, Input } from 'antd';
import { useEffect, useRef } from 'react';
import { Controller, useForm } from 'react-hook-form';
import type { z } from 'zod';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { zodResolver } from '../../../shared/forms/zodResolver';
import type { CodeFormData, CodeFormValues } from '../schemas';

interface CodeFormProps {
  id: string;
  label: string;
  submitLabel: string;
  schema: z.ZodType<CodeFormData, CodeFormValues>;
  pending: boolean;
  error: unknown;
  onSubmit: (code: string) => void;
  danger?: boolean;
}

/** One code field and a button: the confirm step of setup and the "turn off" form. */
export function CodeForm({ id, label, submitLabel, schema, pending, error, onSubmit, danger }: CodeFormProps) {
  const bannerRef = useRef<HTMLDivElement>(null);
  const {
    control,
    handleSubmit,
    setFocus,
    formState: { errors },
  } = useForm<CodeFormValues, unknown, CodeFormData>({ resolver: zodResolver(schema), defaultValues: { code: '' } });

  useEffect(() => {
    if (errors.code) setFocus('code');
  }, [errors, setFocus]);

  useEffect(() => {
    if (error) bannerRef.current?.focus();
  }, [error]);

  return (
    <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit((v) => onSubmit(v.code))(e)}>
      <div ref={bannerRef} tabIndex={-1} style={{ outline: 'none' }}>
        {error !== null && error !== undefined && (
          <Alert
            type="error"
            role="alert"
            showIcon
            title={error instanceof ApiError ? error.message : errorMessage(undefined)}
            style={{ marginBottom: 16 }}
          />
        )}
      </div>
      <Controller
        name="code"
        control={control}
        render={({ field }) => (
          <Form.Item label={label} htmlFor={id} validateStatus={errors.code ? 'error' : ''} help={errors.code?.message}>
            <Input {...field} id={id} autoComplete="one-time-code" aria-invalid={!!errors.code} />
          </Form.Item>
        )}
      />
      <Button type="primary" danger={danger} htmlType="submit" loading={pending}>
        {submitLabel}
      </Button>
    </Form>
  );
}
