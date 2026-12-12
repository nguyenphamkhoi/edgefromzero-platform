import { Alert, Button, Form, Input, Typography } from 'antd';
import { useId, useRef } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { zodResolver } from '../../../shared/forms/zodResolver';
import { useRequestNewsletterSubscription } from '../api';
import { subscribeSchema, type SubscribeFormData, type SubscribeFormValues } from '../schemas';

/** The one answer for every address, known or not (NTF-06 §6). */
export const SUBSCRIBE_SUCCESS_TEXT = 'Check your inbox to confirm';

/**
 * The newsletter form: an address, a hidden honeypot and a button. Reused on `/subscribe/` and under every post (CMS-12),
 * so it lives in the public chunk and takes no layout of its own. The answer reads the same for every address.
 */
export function SubscribeForm({ submitLabel = 'Subscribe' }: { submitLabel?: string }) {
  const id = useId();
  const request = useRequestNewsletterSubscription();
  // `website` is the honeypot (ADR 0012): outside the form state, hidden from people and screen readers; a bot that
  // fills it is sent as it is and the server drops the request.
  const honeypot = useRef<HTMLInputElement>(null);
  const {
    control,
    handleSubmit,
    formState: { errors },
  } = useForm<SubscribeFormValues, unknown, SubscribeFormData>({
    resolver: zodResolver(subscribeSchema),
    defaultValues: { email: '' },
  });

  function onSubmit(values: SubscribeFormData) {
    const website = honeypot.current?.value;
    request.mutate({ email: values.email, ...(website ? { website } : {}) });
  }

  if (request.isSuccess) {
    return (
      <div role="status">
        <Typography.Paragraph strong>{SUBSCRIBE_SUCCESS_TEXT}</Typography.Paragraph>
        <Typography.Paragraph>
          If the address can receive the newsletter, we have sent it a link that works for 7 days. Look in your spam
          folder too.
        </Typography.Paragraph>
      </div>
    );
  }

  const error = request.error instanceof ApiError ? request.error : undefined;
  const fieldError = error?.fieldErrors.find((e) => e.field === 'email')?.message;
  const banner =
    request.isError && !fieldError
      ? error
        ? errorMessage(error.code, error.retryAfter)
        : errorMessage(undefined)
      : undefined;
  const emailError = errors.email?.message ?? fieldError;
  const inputId = `${id}-email`;

  return (
    <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(onSubmit)(e)}>
      {banner && <Alert type="error" role="alert" showIcon title={banner} style={{ marginBottom: 16 }} />}
      <Controller
        name="email"
        control={control}
        render={({ field }) => (
          <Form.Item label="Email" htmlFor={inputId} validateStatus={emailError ? 'error' : ''} help={emailError}>
            <Input {...field} id={inputId} type="email" autoComplete="email" aria-invalid={!!emailError} />
          </Form.Item>
        )}
      />
      <div
        aria-hidden="true"
        data-testid="newsletter-honeypot"
        style={{ position: 'absolute', left: -10000, width: 1, height: 1, overflow: 'hidden' }}
      >
        <input ref={honeypot} name="website" type="text" tabIndex={-1} autoComplete="off" defaultValue="" />
      </div>
      <Button type="primary" htmlType="submit" loading={request.isPending}>
        {submitLabel}
      </Button>
    </Form>
  );
}
