import { Alert, Button, Form, Space, Typography } from 'antd';
import { useEffect, useRef, useState } from 'react';
import { useForm } from 'react-hook-form';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { zodResolver } from '../../../shared/forms/zodResolver';
import { honeypotField, PENDING_NOTICE } from '../antiSpam';
import { usePostReply } from '../api';
import { replySchema, type ReplyFormData, type ReplyFormValues } from '../schemas';
import type { ReplyView, ThreadView } from '../types';
import { Honeypot } from './Honeypot';
import { ReplyBodyField } from './ReplyBodyField';
import { useComposerAids } from './useComposerAids';

/** A Quote block to add at the end of the composer; a new `id` adds it once. */
export interface ComposerQuote {
  id: number;
  html: string;
}

export interface ReplyComposerProps {
  thread: ThreadView;
  /** The reply being answered, or null for the thread. */
  replyTo: number | null;
  onClearReplyTo: () => void;
  quote: ComposerQuote | null;
  onPosted: (reply: ReplyView) => void;
}

/**
 * FRM-04: the reply composer under the reply list (route group `forum-write`). A Quote adds its block at the end of the
 * text and remounts the editor with it; "Reply" on a reply answers that reply.
 */
export function ReplyComposer({ thread, replyTo, onClearReplyTo, quote, onPosted }: ReplyComposerProps) {
  const post = usePostReply(thread.number);
  const [editorKey, setEditorKey] = useState(0);
  const added = useRef<number | null>(null);
  const honeypot = useRef<HTMLInputElement>(null);
  const aids = useComposerAids();
  const [pendingPosted, setPendingPosted] = useState(false);
  const {
    control,
    handleSubmit,
    setError,
    getValues,
    setValue,
    reset,
    formState: { errors },
  } = useForm<ReplyFormValues, unknown, ReplyFormData>({
    resolver: zodResolver(replySchema),
    defaultValues: { bodyHtml: '' },
  });

  useEffect(() => {
    if (!quote || added.current === quote.id) return;
    added.current = quote.id;
    setValue('bodyHtml', getValues('bodyHtml') + quote.html);
    setEditorKey((key) => key + 1);
  }, [quote, getValues, setValue]);

  function submit(values: ReplyFormData) {
    post.mutate(
      {
        bodyHtml: values.bodyHtml,
        ...(replyTo !== null ? { replyToNumber: replyTo } : {}),
        ...honeypotField(honeypot),
      },
      {
        onSuccess: (reply) => {
          setPendingPosted(reply.pending);
          reset({ bodyHtml: '' });
          setEditorKey((key) => key + 1);
          onClearReplyTo();
          onPosted(reply);
        },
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
    <Form
      id="reply-composer"
      layout="vertical"
      noValidate
      onSubmitCapture={(e) => void handleSubmit(submit)(e)}
      style={{ marginTop: 24 }}
    >
      <Typography.Title level={4}>Your reply</Typography.Title>
      {replyTo !== null && (
        <Space style={{ marginBottom: 8 }}>
          <Typography.Text>Replying to #{replyTo}</Typography.Text>
          <Button size="small" type="link" onClick={onClearReplyTo}>
            Reply to the thread instead
          </Button>
        </Space>
      )}
      {post.error && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={post.error instanceof ApiError ? post.error.message : errorMessage(undefined)}
          style={{ marginBottom: 16 }}
        />
      )}
      {pendingPosted && (
        <Alert
          type="info"
          role="status"
          showIcon
          closable
          title={PENDING_NOTICE}
          onClose={() => setPendingPosted(false)}
          style={{ marginBottom: 16 }}
        />
      )}
      <ReplyBodyField
        control={control}
        errors={errors}
        idPrefix="reply-new"
        editorKey={editorKey}
        uploadImage={aids.uploadImage}
        showLinkHint={aids.linkHint}
      />
      <Honeypot id="reply-new-website" inputRef={honeypot} />
      <Button type="primary" htmlType="submit" loading={post.isPending}>
        Post reply
      </Button>
    </Form>
  );
}
