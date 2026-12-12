import { Alert, Checkbox, DatePicker, Form, Input, Modal } from 'antd';
import dayjs from 'dayjs';
import { Controller, useForm, useWatch } from 'react-hook-form';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { useBan, useMute } from '../api';
import { sanctionSchemaFor, type SanctionValues } from '../schemas';

interface SanctionDialogProps {
  userId: string;
  kind: 'ban' | 'mute';
  open: boolean;
  onClose: () => void;
  /** Called once the sanction was saved, before the dialog closes (FRM-12: the queue decides after the mute). */
  onSanctioned?: () => void;
}

const defaults: SanctionValues = { reason: '', forever: false, until: null };

/** IDN-16: a ban (permanent or until a date) or a mute (always until a date, at most a year). */
export function SanctionDialog({ userId, kind, open, onClose, onSanctioned }: SanctionDialogProps) {
  const ban = useBan(userId);
  const mute = useMute(userId);
  const mutation = kind === 'ban' ? ban : mute;
  const {
    control,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<SanctionValues>({ resolver: zodResolver(sanctionSchemaFor(kind)), defaultValues: defaults });
  const forever = useWatch({ control, name: 'forever' });

  function close() {
    mutation.reset();
    reset(defaults);
    onClose();
  }

  function submit(values: SanctionValues) {
    const request = { reason: values.reason, until: values.forever ? undefined : values.until?.toISOString() };
    mutation.mutate(request, {
      onSuccess: () => {
        onSanctioned?.();
        close();
      },
    });
  }

  return (
    <Modal
      title={kind === 'ban' ? 'Ban account' : 'Mute account'}
      open={open}
      okText={kind === 'ban' ? 'Ban account' : 'Mute account'}
      cancelText="Cancel"
      okButtonProps={{ danger: kind === 'ban', loading: mutation.isPending }}
      onOk={() => void handleSubmit(submit)()}
      onCancel={close}
      destroyOnHidden
    >
      <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
        {mutation.error && (
          <Alert
            type="error"
            role="alert"
            showIcon
            title={mutation.error instanceof ApiError ? mutation.error.message : errorMessage(undefined)}
            style={{ marginBottom: 16 }}
          />
        )}
        <Controller
          name="reason"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Reason"
              htmlFor="sanction-reason"
              validateStatus={errors.reason ? 'error' : ''}
              help={errors.reason?.message}
            >
              <Input.TextArea {...field} id="sanction-reason" rows={3} aria-invalid={!!errors.reason} />
            </Form.Item>
          )}
        />
        {kind === 'ban' && (
          <Controller
            name="forever"
            control={control}
            render={({ field }) => (
              <Form.Item>
                <Checkbox checked={field.value} onChange={(e) => field.onChange(e.target.checked)}>
                  Until further notice
                </Checkbox>
              </Form.Item>
            )}
          />
        )}
        <Controller
          name="until"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Until"
              htmlFor="sanction-until"
              validateStatus={errors.until ? 'error' : ''}
              help={errors.until?.message}
            >
              <DatePicker
                id="sanction-until"
                showTime
                disabled={forever}
                value={field.value ? dayjs(field.value) : null}
                onChange={(value) => field.onChange(value ? value.toDate() : null)}
                disabledDate={(date) => date.isBefore(dayjs().startOf('day'))}
              />
            </Form.Item>
          )}
        />
      </Form>
    </Modal>
  );
}
