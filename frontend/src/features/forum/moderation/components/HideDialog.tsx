import { Alert, Form, Input, Modal, Typography } from 'antd';
import { Controller, useForm } from 'react-hook-form';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { hideSchema, REASON_LIMITS, type HideFormData, type HideFormValues } from '../schemas';
import type { HideRequest } from '../types';

export interface HideDialogProps {
  /** "Hide thread" or "Hide reply #3". */
  title: string;
  /** Prefix of the field ids, unique on the page. */
  idPrefix: string;
  pending: boolean;
  error: unknown;
  onHide: (request: HideRequest) => void;
  onClose: () => void;
}

/** FRM-08: hide a thread or a reply with an optional reason (staff only see it); Escape and Cancel close it. */
export function HideDialog({ title, idPrefix, pending, error, onHide, onClose }: HideDialogProps) {
  const {
    control,
    handleSubmit,
    formState: { errors },
  } = useForm<HideFormValues, unknown, HideFormData>({
    resolver: zodResolver(hideSchema),
    defaultValues: { reason: '' },
  });

  const submit = (values: HideFormData) => onHide(values.reason ? { reason: values.reason } : {});

  return (
    <Modal
      title={title}
      open
      okText="Hide"
      okButtonProps={{ danger: true, loading: pending }}
      cancelText="Cancel"
      onOk={() => void handleSubmit(submit)()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
        {error !== null && error !== undefined && (
          <Alert
            type="error"
            role="alert"
            showIcon
            title={error instanceof ApiError ? error.message : errorMessage(undefined)}
            style={{ marginBottom: 16 }}
          />
        )}
        <Typography.Paragraph type="secondary">
          Members no longer see it; moderators can restore it. The reason is shown to staff only.
        </Typography.Paragraph>
        <Controller
          name="reason"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Reason (optional)"
              htmlFor={`${idPrefix}-reason`}
              validateStatus={errors.reason ? 'error' : ''}
              help={errors.reason?.message}
            >
              <Input.TextArea
                id={`${idPrefix}-reason`}
                value={field.value}
                onChange={field.onChange}
                onBlur={field.onBlur}
                ref={field.ref}
                rows={3}
                autoFocus
                count={{ show: true, max: REASON_LIMITS.max }}
                aria-invalid={!!errors.reason}
              />
            </Form.Item>
          )}
        />
      </Form>
    </Modal>
  );
}
