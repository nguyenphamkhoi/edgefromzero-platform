import { Alert, Form, Input, Modal } from 'antd';
import { Controller, useForm } from 'react-hook-form';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { useCreateRedirect, useUpdateRedirect } from '../api';
import { createRedirectSchema, type CreateRedirectFormData, type CreateRedirectFormValues } from '../schemas';
import type { Redirect } from '../types';

interface RedirectDialogProps {
  /** The Redirect whose target changes; `null` to add one. */
  redirect: Redirect | null;
  onClose: () => void;
}

const FIELDS = ['fromPath', 'toPath'] as const;
type Field = (typeof FIELDS)[number];
const isField = (name: string): name is Field => (FIELDS as readonly string[]).includes(name);

/**
 * CMS-06: add a Redirect between two post addresses, or change the target of one. The old address is fixed once
 * created; a target that is itself an old address is stored pointing to where that one leads.
 */
export function RedirectDialog({ redirect, onClose }: RedirectDialogProps) {
  const create = useCreateRedirect();
  const update = useUpdateRedirect(redirect?.id ?? '');
  const save = redirect ? update : create;
  const {
    control,
    handleSubmit,
    setError,
    formState: { errors },
  } = useForm<CreateRedirectFormValues, unknown, CreateRedirectFormData>({
    resolver: zodResolver(createRedirectSchema),
    defaultValues: { fromPath: redirect?.fromPath ?? '/posts/', toPath: redirect?.toPath ?? '/posts/' },
  });

  function showFieldErrors(error: unknown) {
    if (!(error instanceof ApiError)) return;
    for (const problem of error.fieldErrors) {
      if (isField(problem.field)) setError(problem.field, { message: problem.message });
    }
  }

  function submit(values: CreateRedirectFormData) {
    if (redirect) {
      update.mutate({ toPath: values.toPath }, { onSuccess: onClose, onError: showFieldErrors });
    } else {
      create.mutate(values, { onSuccess: onClose, onError: showFieldErrors });
    }
  }

  return (
    <Modal
      title={redirect ? 'Change redirect target' : 'New redirect'}
      open
      okText={redirect ? 'Save' : 'Create'}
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
          name="fromPath"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Old address"
              htmlFor="redirect-from"
              validateStatus={errors.fromPath ? 'error' : ''}
              help={errors.fromPath?.message}
              extra={redirect ? 'The old address of a redirect never changes.' : 'An address no post uses now.'}
            >
              <Input
                {...field}
                id="redirect-from"
                disabled={redirect !== null}
                placeholder="/posts/old-name/"
                aria-invalid={!!errors.fromPath}
              />
            </Form.Item>
          )}
        />
        <Controller
          name="toPath"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Redirects to"
              htmlFor="redirect-to"
              validateStatus={errors.toPath ? 'error' : ''}
              help={errors.toPath?.message}
              extra="The address of an existing post on this site."
            >
              <Input {...field} id="redirect-to" placeholder="/posts/new-name/" aria-invalid={!!errors.toPath} />
            </Form.Item>
          )}
        />
      </Form>
    </Modal>
  );
}
