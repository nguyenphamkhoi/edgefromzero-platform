import { Alert, Form, Modal, Select } from 'antd';
import { Controller, useForm } from 'react-hook-form';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { useForumCategories } from '../../api';
import type { ThreadView } from '../../types';
import { useMoveThread } from '../api';
import { moveSchema, type MoveFormData, type MoveFormValues } from '../schemas';

interface MoveThreadDialogProps {
  thread: ThreadView;
  onClose: () => void;
}

/**
 * FRM-08: move a thread to another Category. The list leaves out the current Category and the system Categories (a move
 * into one is refused); the server also refuses moving a blog discussion.
 */
export function MoveThreadDialog({ thread, onClose }: MoveThreadDialogProps) {
  const categories = useForumCategories();
  const move = useMoveThread(thread.number);
  const {
    control,
    handleSubmit,
    formState: { errors },
  } = useForm<MoveFormValues, unknown, MoveFormData>({
    resolver: zodResolver(moveSchema),
    defaultValues: { categoryId: '' },
  });
  const targets = (categories.data ?? []).filter((category) => !category.system && category.id !== thread.category.id);

  const failure = move.error ?? categories.error;

  const submit = (values: MoveFormData) => move.mutate({ categoryId: values.categoryId }, { onSuccess: onClose });

  return (
    <Modal
      title="Move thread"
      open
      okText="Move"
      okButtonProps={{ loading: move.isPending }}
      cancelText="Cancel"
      onOk={() => void handleSubmit(submit)()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
        {failure && (
          <Alert
            type="error"
            role="alert"
            showIcon
            title={failure instanceof ApiError ? failure.message : errorMessage(undefined)}
            style={{ marginBottom: 16 }}
          />
        )}
        <Controller
          name="categoryId"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Category"
              htmlFor="thread-move-category"
              validateStatus={errors.categoryId ? 'error' : ''}
              help={errors.categoryId?.message}
            >
              <Select
                id="thread-move-category"
                value={field.value || undefined}
                onChange={field.onChange}
                onBlur={field.onBlur}
                loading={categories.isPending}
                placeholder="Choose a category"
                options={targets.map((category) => ({ value: category.id, label: category.name }))}
                aria-invalid={!!errors.categoryId}
                autoFocus
              />
            </Form.Item>
          )}
        />
      </Form>
    </Modal>
  );
}
