import { Alert, Form, Modal } from 'antd';
import { useForm } from 'react-hook-form';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { zodResolver } from '../../../shared/forms/zodResolver';
import { useEditReply } from '../api';
import { replySchema, type ReplyFormData, type ReplyFormValues } from '../schemas';
import type { ReplyView, ThreadView } from '../types';
import { ReplyBodyField } from './ReplyBodyField';

export interface ReplyEditDialogProps {
  thread: ThreadView;
  reply: ReplyView;
  onClose: () => void;
}

/** FRM-04: edit a reply's body (the author within 24 hours, a moderator always). */
export function ReplyEditDialog({ thread, reply, onClose }: ReplyEditDialogProps) {
  const edit = useEditReply(thread.number, reply.number);
  const {
    control,
    handleSubmit,
    setError,
    formState: { errors },
  } = useForm<ReplyFormValues, unknown, ReplyFormData>({
    resolver: zodResolver(replySchema),
    defaultValues: { bodyHtml: reply.bodyHtml ?? '' },
  });

  function submit(values: ReplyFormData) {
    edit.mutate(
      { bodyHtml: values.bodyHtml, version: reply.version },
      {
        onSuccess: () => onClose(),
        onError: (error) => {
          if (!(error instanceof ApiError)) return;
          for (const problem of error.fieldErrors) {
            if (problem.field === 'bodyHtml') setError('bodyHtml', { message: problem.message });
          }
        },
      },
    );
  }

  return (
    <Modal
      title={`Edit reply #${reply.number}`}
      open
      width={800}
      okText="Save"
      cancelText="Cancel"
      okButtonProps={{ loading: edit.isPending }}
      onOk={() => void handleSubmit(submit)()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
        {edit.error && (
          <Alert
            type="error"
            role="alert"
            showIcon
            title={edit.error instanceof ApiError ? edit.error.message : errorMessage(undefined)}
            style={{ marginBottom: 16 }}
          />
        )}
        <ReplyBodyField control={control} errors={errors} idPrefix="reply-edit" />
      </Form>
    </Modal>
  );
}
