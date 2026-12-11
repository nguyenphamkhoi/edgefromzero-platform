import { Alert, Form, Input, InputNumber, Modal, Radio, Switch } from 'antd';
import { Controller, useForm, useWatch } from 'react-hook-form';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { useCreateCategory, useUpdateCategory } from '../api';
import {
  categorySchema,
  EMPTY_CATEGORY,
  LIMITS,
  toFormValues,
  toRequest,
  type CategoryFormData,
  type CategoryFormValues,
} from '../schemas';
import { WHO_CAN_START_LABELS, type AdminCategory, type WhoCanStart } from '../types';

interface CategoryDialogProps {
  /** The Category to edit; `null` to create one. */
  category: AdminCategory | null;
  onClose: () => void;
}

const FIELDS = ['name', 'slug', 'description', 'position', 'colour', 'whoCanStart', 'qaMode'] as const;
type Field = (typeof FIELDS)[number];
const isField = (name: string): name is Field => (FIELDS as readonly string[]).includes(name);

/** FRM-01: create or edit a Category. The slug is fixed at creation; a system category keeps its rules. */
export function CategoryDialog({ category, onClose }: CategoryDialogProps) {
  const create = useCreateCategory();
  const update = useUpdateCategory(category?.id ?? '');
  const save = category ? update : create;
  const locked = category?.system === true;
  const {
    control,
    handleSubmit,
    setError,
    formState: { errors },
  } = useForm<CategoryFormValues, unknown, CategoryFormData>({
    resolver: zodResolver(categorySchema),
    defaultValues: category ? toFormValues(category) : EMPTY_CATEGORY,
  });
  const swatch = useWatch({ control, name: 'colour' });

  function showFieldErrors(error: unknown) {
    if (!(error instanceof ApiError)) return;
    for (const problem of error.fieldErrors) {
      if (isField(problem.field)) setError(problem.field, { message: problem.message });
    }
  }

  function submit(values: CategoryFormData) {
    const request = toRequest(values);
    if (category) {
      // The slug never changes, so the edit does not send it.
      const { name, description, position, colour, whoCanStart, qaMode } = request;
      update.mutate(
        { name, description, position, colour, whoCanStart, qaMode, version: category.version },
        { onSuccess: onClose, onError: showFieldErrors },
      );
    } else {
      create.mutate(request, { onSuccess: onClose, onError: showFieldErrors });
    }
  }

  return (
    <Modal
      title={category ? 'Edit category' : 'New category'}
      open
      okText={category ? 'Save' : 'Create'}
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
              htmlFor="category-name"
              validateStatus={errors.name ? 'error' : ''}
              help={errors.name?.message}
            >
              <Input
                {...field}
                id="category-name"
                count={{ show: true, max: LIMITS.nameMax }}
                aria-invalid={!!errors.name}
              />
            </Form.Item>
          )}
        />
        <Controller
          name="slug"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Slug"
              htmlFor="category-slug"
              validateStatus={errors.slug ? 'error' : ''}
              help={errors.slug?.message ?? (category ? 'The slug never changes, so links keep working.' : undefined)}
              extra={category ? undefined : `The address /forum/c/${field.value || '…'}; it cannot change later.`}
            >
              <Input {...field} id="category-slug" disabled={category !== null} aria-invalid={!!errors.slug} />
            </Form.Item>
          )}
        />
        <Controller
          name="description"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Description"
              htmlFor="category-description"
              validateStatus={errors.description ? 'error' : ''}
              help={errors.description?.message}
            >
              <Input.TextArea
                {...field}
                id="category-description"
                rows={3}
                count={{ show: true, max: LIMITS.description }}
                aria-invalid={!!errors.description}
              />
            </Form.Item>
          )}
        />
        <Controller
          name="position"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Position"
              htmlFor="category-position"
              validateStatus={errors.position ? 'error' : ''}
              help={errors.position?.message}
              extra="Lower numbers come first; equal positions sort by name."
            >
              <InputNumber
                id="category-position"
                value={field.value}
                onChange={(value) => field.onChange(value)}
                onBlur={field.onBlur}
                aria-invalid={!!errors.position}
              />
            </Form.Item>
          )}
        />
        <Controller
          name="colour"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Colour"
              htmlFor="category-colour"
              validateStatus={errors.colour ? 'error' : ''}
              help={errors.colour?.message}
            >
              <Input
                {...field}
                id="category-colour"
                placeholder="#2563eb"
                aria-invalid={!!errors.colour}
                prefix={
                  <span
                    aria-hidden
                    style={{ display: 'inline-block', width: 14, height: 14, borderRadius: 2, background: swatch }}
                  />
                }
              />
            </Form.Item>
          )}
        />
        {locked && (
          <Alert
            type="info"
            showIcon
            title="A system category keeps who may start threads and its Q&A mode."
            style={{ marginBottom: 16 }}
          />
        )}
        <Controller
          name="whoCanStart"
          control={control}
          render={({ field }) => (
            <Form.Item label="Who may start threads">
              <Radio.Group
                aria-label="Who may start threads"
                value={field.value}
                disabled={locked}
                onChange={(e) => field.onChange(e.target.value as WhoCanStart)}
                options={(Object.keys(WHO_CAN_START_LABELS) as WhoCanStart[]).map((value) => ({
                  value,
                  label: WHO_CAN_START_LABELS[value],
                }))}
              />
            </Form.Item>
          )}
        />
        <Controller
          name="qaMode"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Q&A mode"
              htmlFor="category-qa"
              extra="Threads are questions that can get an accepted answer."
            >
              <Switch
                id="category-qa"
                checked={field.value}
                disabled={locked}
                onChange={(checked) => field.onChange(checked)}
              />
            </Form.Item>
          )}
        />
      </Form>
    </Modal>
  );
}
