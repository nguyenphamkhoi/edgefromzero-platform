import { Alert, Form, Modal } from 'antd';
import { useForm } from 'react-hook-form';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { zodResolver } from '../../../shared/forms/zodResolver';
import { useEditThread, useForumTags } from '../api';
import { threadSchema, toFormValues, toTagIds, type ThreadFormData, type ThreadFormValues } from '../schemas';
import type { ThreadView } from '../types';
import { ThreadFields } from './ThreadFields';

interface ThreadEditDialogProps {
  thread: ThreadView;
  /** Called with the saved thread, or without one when the dialog is cancelled. */
  onClose: (saved?: ThreadView) => void;
}

/** FRM-03: edit a thread's title and first post (the author within 24 hours, a moderator always); FRM-02: its Tags. */
export function ThreadEditDialog({ thread, onClose }: ThreadEditDialogProps) {
  const edit = useEditThread(thread.number);
  const tags = useForumTags();
  const {
    control,
    handleSubmit,
    setError,
    formState: { errors },
  } = useForm<ThreadFormValues, unknown, ThreadFormData>({
    resolver: zodResolver(threadSchema),
    defaultValues: toFormValues(thread),
  });

  function submit(values: ThreadFormData) {
    edit.mutate(
      {
        title: values.title,
        bodyHtml: values.bodyHtml,
        version: thread.version,
        // FRM-02: `tagIds` replaces the thread's Tags; without the Tag list the edit leaves them as they are.
        ...(tags.data ? { tagIds: toTagIds(values.tags, tags.data) } : {}),
      },
      {
        onSuccess: (saved) => onClose(saved),
        onError: (error) => {
          if (!(error instanceof ApiError)) return;
          for (const problem of error.fieldErrors) {
            if (problem.field === 'title' || problem.field === 'bodyHtml') {
              setError(problem.field, { message: problem.message });
            } else if (problem.field.startsWith('tagIds')) {
              setError('tags', { message: problem.message });
            }
          }
        },
      },
    );
  }

  return (
    <Modal
      title="Edit thread"
      open
      width={800}
      okText="Save"
      cancelText="Cancel"
      okButtonProps={{ loading: edit.isPending }}
      onOk={() => void handleSubmit(submit)()}
      onCancel={() => onClose()}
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
        <ThreadFields control={control} errors={errors} idPrefix="thread-edit" />
      </Form>
    </Modal>
  );
}
