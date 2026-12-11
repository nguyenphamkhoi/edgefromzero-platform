import { Alert, Form, Input, Modal } from 'antd';
import { Controller, useForm, useWatch } from 'react-hook-form';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { useCreateTag, useRenameTag } from '../api';
import { LIMITS, slugOf, tagSchema, type TagFormData, type TagFormValues } from '../schemas';
import type { AdminTag } from '../types';

interface TagDialogProps {
  /** The Tag to rename; `null` to add one. */
  tag: AdminTag | null;
  onClose: () => void;
}

/** FRM-02: add a Tag or rename one. The slug is made from the first name and never changes. */
export function TagDialog({ tag, onClose }: TagDialogProps) {
  const create = useCreateTag();
  const rename = useRenameTag(tag?.id ?? '');
  const save = tag ? rename : create;
  const {
    control,
    handleSubmit,
    setError,
    formState: { errors },
  } = useForm<TagFormValues, unknown, TagFormData>({
    resolver: zodResolver(tagSchema),
    defaultValues: { name: tag?.name ?? '' },
  });
  const name = useWatch({ control, name: 'name' });

  function showFieldErrors(error: unknown) {
    if (!(error instanceof ApiError)) return;
    for (const problem of error.fieldErrors) {
      if (problem.field === 'name') setError('name', { message: problem.message });
    }
  }

  function submit(values: TagFormData) {
    save.mutate({ name: values.name }, { onSuccess: onClose, onError: showFieldErrors });
  }

  const address = tag ? tag.slug : slugOf(name) || '…';
  return (
    <Modal
      title={tag ? 'Rename tag' : 'New tag'}
      open
      okText={tag ? 'Save' : 'Create'}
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
              htmlFor="tag-name"
              validateStatus={errors.name ? 'error' : ''}
              help={errors.name?.message}
              extra={
                tag
                  ? `The address /forum/tag/${address} stays the same.`
                  : `The address /forum/tag/${address}; it does not change on a rename.`
              }
            >
              <Input
                {...field}
                id="tag-name"
                count={{ show: true, max: LIMITS.nameMax }}
                aria-invalid={!!errors.name}
              />
            </Form.Item>
          )}
        />
      </Form>
    </Modal>
  );
}
