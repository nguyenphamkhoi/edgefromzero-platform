import { Alert, Form, Input, Modal, Select } from 'antd';
import { Controller, useForm } from 'react-hook-form';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { useCreateMistake, useUpdateMistake } from '../api';
import { mistakeSchema, toUpdateRequest, type MistakeFormData, type MistakeFormValues } from '../schemas';
import { MISTAKE_GROUPS, type Mistake, type MistakeGroup } from '../types';

interface MistakeDialogProps {
  /** The Mistake to rename or regroup; `null` to add one. */
  mistake: Mistake | null;
  /** The group a new Mistake starts in. */
  group?: MistakeGroup;
  onClose: () => void;
}

const isField = (name: string): name is keyof MistakeFormValues => name === 'group' || name === 'name';

/** JRN-09: add a custom Mistake, or rename and regroup one (a default too). */
export function MistakeDialog({ mistake, group = 'PLAN', onClose }: MistakeDialogProps) {
  const create = useCreateMistake();
  const update = useUpdateMistake();
  const save = mistake ? update : create;
  const {
    control,
    handleSubmit,
    setError,
    formState: { errors },
  } = useForm<MistakeFormValues, unknown, MistakeFormData>({
    resolver: zodResolver(mistakeSchema),
    defaultValues: mistake ? { group: mistake.group, name: mistake.name } : { group, name: '' },
  });

  function showFieldErrors(error: unknown) {
    if (!(error instanceof ApiError)) return;
    for (const problem of error.fieldErrors) {
      if (isField(problem.field)) setError(problem.field, { message: problem.message });
    }
  }

  function submit(values: MistakeFormData) {
    if (mistake) {
      update.mutate(
        { id: mistake.id, request: toUpdateRequest(mistake, values) },
        { onSuccess: onClose, onError: showFieldErrors },
      );
    } else {
      create.mutate(values, { onSuccess: onClose, onError: showFieldErrors });
    }
  }

  return (
    <Modal
      title={mistake ? 'Edit mistake' : 'New mistake'}
      open
      okText={mistake ? 'Save' : 'Create'}
      cancelText="Cancel"
      okButtonProps={{ loading: save.isPending }}
      onOk={() => void handleSubmit(submit)()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
        {save.error && (
          <Alert
            type="error"
            role="alert"
            showIcon
            title={save.error instanceof ApiError ? save.error.message : errorMessage(undefined)}
            style={{ marginBottom: 16 }}
          />
        )}
        <Controller
          name="name"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Name"
              htmlFor="mistake-name"
              validateStatus={errors.name ? 'error' : ''}
              help={errors.name?.message}
            >
              <Input {...field} id="mistake-name" maxLength={60} aria-invalid={!!errors.name} />
            </Form.Item>
          )}
        />
        <Controller
          name="group"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Group"
              htmlFor="mistake-group"
              validateStatus={errors.group ? 'error' : ''}
              help={errors.group?.message}
            >
              <Select
                id="mistake-group"
                value={field.value}
                onChange={field.onChange}
                onBlur={field.onBlur}
                options={MISTAKE_GROUPS.map((entry) => ({ value: entry.value, label: entry.label }))}
              />
            </Form.Item>
          )}
        />
      </Form>
    </Modal>
  );
}
