import { Alert, Button, Form, Input, Modal, Typography } from 'antd';
import { useState } from 'react';
import { Controller, useForm, useWatch } from 'react-hook-form';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import type { PostView } from '../../posts/types';
import { useChangePostSlug } from '../api';
import { changeSlugSchema, type ChangeSlugFormData, type ChangeSlugFormValues } from '../schemas';

/** In this dialog `SLUG_TAKEN` means another post holds the chosen address, not a lost race on save. */
function problem(error: unknown): string {
  if (!(error instanceof ApiError)) return errorMessage(undefined);
  return error.code === 'SLUG_TAKEN' ? 'Another post uses this address. Choose another.' : error.message;
}

interface ChangeAddressDialogProps {
  post: PostView;
  onClose: () => void;
  onChanged?: (saved: PostView) => void;
}

function ChangeAddressDialog({ post, onClose, onChanged }: ChangeAddressDialogProps) {
  const change = useChangePostSlug(post.id);
  const {
    control,
    handleSubmit,
    formState: { errors },
  } = useForm<ChangeSlugFormValues, unknown, ChangeSlugFormData>({
    resolver: zodResolver(changeSlugSchema),
    defaultValues: { newSlug: post.slug },
  });
  const newSlug = useWatch({ control, name: 'newSlug' }).trim();

  function submit(values: ChangeSlugFormData) {
    change.mutate(
      { newSlug: values.newSlug, version: post.version },
      {
        onSuccess: (saved) => {
          onChanged?.(saved);
          onClose();
        },
      },
    );
  }

  return (
    <Modal
      title="Change address"
      open
      okText="Change address"
      cancelText="Cancel"
      okButtonProps={{ loading: change.isPending }}
      onOk={() => void handleSubmit(submit)()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
        {change.error && (
          <Alert type="error" role="alert" showIcon title={problem(change.error)} style={{ marginBottom: 16 }} />
        )}
        <Controller
          name="newSlug"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="New slug"
              htmlFor="post-new-slug"
              validateStatus={errors.newSlug ? 'error' : ''}
              help={errors.newSlug?.message}
            >
              <Input {...field} id="post-new-slug" aria-invalid={!!errors.newSlug} />
            </Form.Item>
          )}
        />
        <Typography.Paragraph>
          Old address: <Typography.Text code>/posts/{post.slug}/</Typography.Text>
          <br />
          New address: <Typography.Text code>/posts/{newSlug || '…'}/</Typography.Text>
        </Typography.Paragraph>
        <Typography.Paragraph type="secondary">
          A redirect from the old address to the new one is created, so existing links keep working.
        </Typography.Paragraph>
      </Form>
    </Modal>
  );
}

interface ChangeAddressButtonProps {
  post: PostView;
  onChanged?: (saved: PostView) => void;
}

/**
 * CMS-06 on the post editor: once a post's address is frozen (first publication), an Administrator changes it here,
 * always together with a redirect from the old address. Hidden for an address that still follows the title.
 */
export function ChangeAddressButton({ post, onChanged }: ChangeAddressButtonProps) {
  const [open, setOpen] = useState(false);
  if (!post.slugFrozen) return null;
  return (
    <Can perm="REDIRECT_MANAGE">
      <Button size="small" onClick={() => setOpen(true)}>
        Change address
      </Button>
      {open && <ChangeAddressDialog post={post} onClose={() => setOpen(false)} onChanged={onChanged} />}
    </Can>
  );
}
