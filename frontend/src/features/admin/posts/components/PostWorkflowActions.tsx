import { Alert, Button, DatePicker, Form, Input, Modal, Space, Tag, Typography } from 'antd';
import dayjs from 'dayjs';
import { useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { imagesWithoutAlt } from '../../../../shared/richtext/images';
import { useApprovePost, useSendBackPost, useSubmitPost, useUnpublishPost } from '../api';
import { formatInZone, fromWallTime, toWallTime } from '../../../../shared/time/zonedTime';
import { approveAtSchema, COMMENT_MAX, sendBackSchema, type ApproveAtValues, type SendBackValues } from '../schemas';
import { STATUS_LABELS, type PostStatus, type PostView } from '../types';

const STATUS_COLORS: Record<PostStatus, string | undefined> = {
  DRAFT: undefined,
  IN_REVIEW: 'gold',
  SCHEDULED: 'blue',
  PUBLISHED: 'green',
  UNPUBLISHED: 'red',
};

function ErrorAlert({ error }: { error: unknown }) {
  if (error === null || error === undefined) return null;
  return (
    <Alert
      type="error"
      role="alert"
      showIcon
      title={error instanceof ApiError ? error.message : errorMessage(undefined)}
      style={{ marginTop: 16 }}
    />
  );
}

/** Called after an action: `onDone` with the saved post, `onError` with the error (also shown here). */
interface Outcome {
  onDone?: (saved: PostView) => void;
  onError?: (error: unknown) => void;
}

interface DialogProps extends Outcome {
  postId: string;
  open: boolean;
  onClose: () => void;
}

const NO_TIME: ApproveAtValues = { publishAt: null };

function ApproveAtDialog({ postId, open, onClose, onDone, onError, timeZone }: DialogProps & { timeZone?: string }) {
  const approve = useApprovePost(postId);
  const {
    control,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<ApproveAtValues>({ resolver: zodResolver(approveAtSchema), defaultValues: NO_TIME });

  function close() {
    approve.reset();
    reset(NO_TIME);
    onClose();
  }

  function submit(values: ApproveAtValues) {
    approve.mutate(
      { publishAt: values.publishAt?.toISOString() },
      {
        onSuccess: (saved) => {
          close();
          onDone?.(saved);
        },
        onError,
      },
    );
  }

  return (
    <Modal
      title="Approve at a time"
      open={open}
      okText="Schedule"
      cancelText="Cancel"
      okButtonProps={{ loading: approve.isPending }}
      onOk={() => void handleSubmit(submit)()}
      onCancel={close}
      destroyOnHidden
    >
      <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
        <Controller
          name="publishAt"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Publish at"
              htmlFor="post-publish-at"
              validateStatus={errors.publishAt ? 'error' : ''}
              help={
                errors.publishAt?.message ??
                (timeZone ? `In your profile's time zone (${timeZone}).` : 'In your local time.')
              }
            >
              <DatePicker
                id="post-publish-at"
                showTime={{ format: 'HH:mm' }}
                format="YYYY-MM-DD HH:mm"
                value={field.value ? dayjs(timeZone ? toWallTime(field.value, timeZone) : field.value) : null}
                onChange={(value) =>
                  field.onChange(value ? (timeZone ? fromWallTime(value.toDate(), timeZone) : value.toDate()) : null)
                }
                disabledDate={(date) =>
                  date.isBefore(dayjs(timeZone ? toWallTime(new Date(), timeZone) : new Date()).startOf('day'))
                }
                aria-invalid={!!errors.publishAt}
              />
            </Form.Item>
          )}
        />
      </Form>
      <ErrorAlert error={approve.error} />
    </Modal>
  );
}

const NO_COMMENT: SendBackValues = { comment: '' };

function SendBackDialog({ postId, open, onClose, onDone, onError }: DialogProps) {
  const sendBack = useSendBackPost(postId);
  const {
    control,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<SendBackValues>({ resolver: zodResolver(sendBackSchema), defaultValues: NO_COMMENT });

  function close() {
    sendBack.reset();
    reset(NO_COMMENT);
    onClose();
  }

  function submit(values: SendBackValues) {
    sendBack.mutate(
      { comment: values.comment.trim() },
      {
        onSuccess: (saved) => {
          close();
          onDone?.(saved);
        },
        onError,
      },
    );
  }

  return (
    <Modal
      title="Send back to the author"
      open={open}
      okText="Send back"
      cancelText="Cancel"
      okButtonProps={{ loading: sendBack.isPending }}
      onOk={() => void handleSubmit(submit)()}
      onCancel={close}
      destroyOnHidden
    >
      <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
        <Controller
          name="comment"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Review comment"
              htmlFor="post-review-comment"
              validateStatus={errors.comment ? 'error' : ''}
              help={errors.comment?.message ?? 'The post returns to Draft; the author sees this comment.'}
            >
              <Input.TextArea
                {...field}
                id="post-review-comment"
                rows={4}
                count={{ show: true, max: COMMENT_MAX }}
                aria-invalid={!!errors.comment}
              />
            </Form.Item>
          )}
        />
      </Form>
      <ErrorAlert error={sendBack.error} />
    </Modal>
  );
}

function UnpublishDialog({ postId, open, onClose }: DialogProps) {
  const unpublish = useUnpublishPost(postId);

  function close() {
    unpublish.reset();
    onClose();
  }

  return (
    <Modal
      title="Unpublish this post?"
      open={open}
      okText="Unpublish"
      cancelText="Cancel"
      okButtonProps={{ danger: true, loading: unpublish.isPending }}
      onOk={() => unpublish.mutate(undefined, { onSuccess: close })}
      onCancel={close}
      destroyOnHidden
    >
      <Typography.Paragraph>
        The post leaves the blog at once. Its address stays reserved; submit it again to bring it back.
      </Typography.Paragraph>
      <ErrorAlert error={unpublish.error} />
    </Modal>
  );
}

type Dialog = 'approve-at' | 'send-back' | 'unpublish' | null;

interface PostWorkflowActionsProps extends Outcome {
  post: Pick<PostView, 'id' | 'status' | 'scheduledAt' | 'bodyHtml'>;
  /** The IANA zone "Approve at…" picks in and times show in (ADM-07: the profile's); the browser's when absent. */
  timeZone?: string;
}

/**
 * CMS-02: the post's status and the Publishing workflow's buttons, each behind its permission. Used on the post editor
 * page and on the review queue (ADM-07), which passes the profile's time zone and follows each outcome.
 */
export function PostWorkflowActions({ post, timeZone, onDone, onError }: PostWorkflowActionsProps) {
  const submit = useSubmitPost(post.id);
  const approve = useApprovePost(post.id);
  const [dialog, setDialog] = useState<Dialog>(null);
  const close = () => setDialog(null);
  const status = post.status;
  const inlineError = submit.error ?? approve.error;
  // CMS-07: the saved body's images need alt text before review (the server answers 409 POST_IMAGE_ALT_MISSING too).
  const missingAlt = imagesWithoutAlt(post.bodyHtml);

  return (
    <div style={{ marginBottom: 16 }}>
      <Space wrap>
        <Tag color={STATUS_COLORS[status]}>{STATUS_LABELS[status]}</Tag>
        {status === 'SCHEDULED' && post.scheduledAt && (
          <Typography.Text type="secondary">Scheduled for {formatInZone(post.scheduledAt, timeZone)}</Typography.Text>
        )}
        {(status === 'DRAFT' || status === 'UNPUBLISHED') && (
          <Can perm="POST_SUBMIT">
            <Button type="primary" loading={submit.isPending} disabled={missingAlt > 0} onClick={() => submit.mutate()}>
              Submit for review
            </Button>
            {missingAlt > 0 && (
              <Typography.Text type="danger">
                {missingAlt === 1 ? 'An image has' : `${missingAlt} images have`} no alt text: add it and save before
                submitting.
              </Typography.Text>
            )}
          </Can>
        )}
        {status === 'IN_REVIEW' && (
          <Can perm="POST_PUBLISH">
            <Button
              type="primary"
              loading={approve.isPending}
              onClick={() => approve.mutate({}, { onSuccess: onDone, onError })}
            >
              Approve now
            </Button>
            <Button onClick={() => setDialog('approve-at')}>Approve at…</Button>
          </Can>
        )}
        {(status === 'IN_REVIEW' || status === 'SCHEDULED') && (
          <Can perm="POST_PUBLISH">
            <Button onClick={() => setDialog('send-back')}>Send back</Button>
          </Can>
        )}
        {status === 'PUBLISHED' && (
          <Can perm="POST_PUBLISH">
            <Button danger onClick={() => setDialog('unpublish')}>
              Unpublish
            </Button>
          </Can>
        )}
      </Space>
      <ErrorAlert error={inlineError} />
      <ApproveAtDialog
        postId={post.id}
        open={dialog === 'approve-at'}
        onClose={close}
        onDone={onDone}
        onError={onError}
        timeZone={timeZone}
      />
      <SendBackDialog
        postId={post.id}
        open={dialog === 'send-back'}
        onClose={close}
        onDone={onDone}
        onError={onError}
      />
      <UnpublishDialog postId={post.id} open={dialog === 'unpublish'} onClose={close} />
    </div>
  );
}
