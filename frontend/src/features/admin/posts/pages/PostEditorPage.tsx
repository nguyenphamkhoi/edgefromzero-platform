import { Alert, Button, Form, Input, Select, Space, Typography } from 'antd';
import { useEffect, useState } from 'react';
import { Controller, useForm, useWatch } from 'react-hook-form';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { hasPerm, useAuthStore } from '../../../../shared/auth/authStore';
import { Can } from '../../../../shared/auth/Can';
import { PageSpinner } from '../../../../shared/components/PageSpinner';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { LazyRichTextEditor } from '../../../../shared/richtext/LazyRichTextEditor';
import type { ImageUploader } from '../../../../shared/richtext/editor/RichTextEditor';
import { RichTextView } from '../../../../shared/richtext/RichTextView';
import { ChangeAddressButton } from '../../redirects/components/ChangeAddressButton';
import { useCreatePost, useEditPost, usePost, useUploadPostImage } from '../api';
import { CoverPicker } from '../components/CoverPicker';
import { PostRevisionsPanel } from '../components/PostRevisionsPanel';
import { PostWorkflowActions } from '../components/PostWorkflowActions';
import { SharePreviewButton } from '../components/SharePreviewButton';
import {
  EMPTY_POST,
  LIMITS,
  postSchema,
  toFormValues,
  toRequest,
  type PostFormData,
  type PostFormValues,
} from '../schemas';
import { isLocked, KIND_LABELS, POST_KINDS, SITE_AUTHOR, type PostView } from '../types';

const FIELDS = [
  'title',
  'excerpt',
  'kind',
  'errorText',
  'topics',
  'coverAlt',
  'youtubeId',
  'repoRef',
  'bodyHtml',
] as const;
type Field = (typeof FIELDS)[number];

function isField(name: string): name is Field {
  return (FIELDS as readonly string[]).includes(name);
}

interface PostFormProps {
  post?: PostView;
  /** Loads the newest version of the post into a fresh form (after `409 POST_VERSION_CONFLICT`). */
  onReload?: () => void;
  /** In review or Scheduled (CMS-02): every field is shown but cannot be changed. */
  readOnly?: boolean;
  /** Told whether the form holds unsaved changes (the Share preview dialog warns about them, CMS-15). */
  onDirtyChange?: (dirty: boolean) => void;
}

function PostForm({ post, onReload, readOnly = false, onDirtyChange }: PostFormProps) {
  const navigate = useNavigate();
  const create = useCreatePost();
  const edit = useEditPost(post?.id ?? '');
  const save = post ? edit : create;
  const upload = useUploadPostImage();
  const canUpload = useAuthStore((s) => hasPerm(s.user, 'POST_IMAGE_UPLOAD'));
  const uploadImage: ImageUploader | undefined = canUpload
    ? (file, onProgress) => upload.mutateAsync({ file, onProgress })
    : undefined;
  const {
    control,
    handleSubmit,
    reset,
    setError,
    setFocus,
    setValue,
    formState: { errors, isDirty },
  } = useForm<PostFormValues, unknown, PostFormData>({
    resolver: zodResolver(postSchema),
    defaultValues: post ? toFormValues(post) : EMPTY_POST,
  });

  useEffect(() => {
    onDirtyChange?.(isDirty);
  }, [isDirty, onDirtyChange]);

  const firstInvalid = FIELDS.find((name) => errors[name]);
  useEffect(() => {
    if (firstInvalid && firstInvalid !== 'bodyHtml') setFocus(firstInvalid);
  }, [firstInvalid, errors, setFocus]);

  function showFieldErrors(error: unknown) {
    if (!(error instanceof ApiError)) return;
    for (const problem of error.fieldErrors) {
      if (isField(problem.field)) setError(problem.field, { message: problem.message });
    }
  }

  function submit(values: PostFormData) {
    const request = toRequest(values);
    if (post) {
      edit.mutate(
        { ...request, version: post.version },
        { onSuccess: (saved) => reset(toFormValues(saved)), onError: showFieldErrors },
      );
    } else {
      create.mutate(request, {
        onSuccess: (saved) => navigate(`/admin/posts/${saved.id}`, { replace: true }),
        onError: showFieldErrors,
      });
    }
  }

  const kind = useWatch({ control, name: 'kind' });
  const coverKey = useWatch({ control, name: 'coverKey' });
  const coverAlt = useWatch({ control, name: 'coverAlt' });
  const failure = save.error instanceof ApiError ? save.error : undefined;

  return (
    <Form
      layout="vertical"
      noValidate
      disabled={readOnly}
      onSubmitCapture={(e) => {
        if (readOnly) e.preventDefault();
        else void handleSubmit(submit)(e);
      }}
    >
      {readOnly && (
        <Alert
          type="info"
          showIcon
          title="This post is in review or scheduled, so it cannot be edited. An administrator can send it back to Draft."
          style={{ marginBottom: 16 }}
        />
      )}
      {save.isError && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={failure ? failure.message : errorMessage(undefined)}
          action={
            failure?.code === 'POST_VERSION_CONFLICT' && onReload ? (
              <Button size="small" onClick={onReload}>
                Load the latest version
              </Button>
            ) : undefined
          }
          style={{ marginBottom: 16 }}
        />
      )}
      {edit.isSuccess && !isDirty && (
        <Alert type="success" role="status" showIcon title="The post is saved." style={{ marginBottom: 16 }} />
      )}
      <Controller
        name="title"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Title"
            htmlFor="post-title"
            validateStatus={errors.title ? 'error' : ''}
            help={errors.title?.message}
          >
            <Input {...field} id="post-title" count={{ show: true, max: LIMITS.title }} aria-invalid={!!errors.title} />
          </Form.Item>
        )}
      />
      <Controller
        name="excerpt"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Excerpt"
            htmlFor="post-excerpt"
            validateStatus={errors.excerpt ? 'error' : ''}
            help={errors.excerpt?.message ?? `${LIMITS.excerptMin} to ${LIMITS.excerptMax} characters.`}
          >
            <Input.TextArea
              {...field}
              id="post-excerpt"
              rows={3}
              count={{ show: true, max: LIMITS.excerptMax }}
              aria-invalid={!!errors.excerpt}
            />
          </Form.Item>
        )}
      />
      <Controller
        name="kind"
        control={control}
        render={({ field }) => (
          <Form.Item label="Kind" htmlFor="post-kind">
            <Select
              {...field}
              id="post-kind"
              style={{ maxWidth: 240 }}
              options={POST_KINDS.map((value) => ({ value, label: KIND_LABELS[value] }))}
            />
          </Form.Item>
        )}
      />
      {kind === 'gotcha' && (
        <Controller
          name="errorText"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Error text"
              htmlFor="post-error-text"
              validateStatus={errors.errorText ? 'error' : ''}
              help={errors.errorText?.message ?? 'The error message this gotcha explains.'}
            >
              <Input
                {...field}
                id="post-error-text"
                count={{ show: true, max: LIMITS.errorText }}
                aria-invalid={!!errors.errorText}
              />
            </Form.Item>
          )}
        />
      )}
      <Controller
        name="topics"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Topics"
            htmlFor="post-topics"
            validateStatus={errors.topics ? 'error' : ''}
            help={
              errors.topics?.message ??
              (Array.isArray(errors.topics) ? errors.topics.find((e) => e?.message)?.message : undefined) ??
              `1 to ${LIMITS.topics} topics; type a name and press Enter.`
            }
          >
            <Select
              {...field}
              id="post-topics"
              mode="tags"
              tokenSeparators={[',']}
              open={false}
              suffixIcon={null}
              aria-invalid={!!errors.topics}
            />
          </Form.Item>
        )}
      />
      <Form.Item label="Cover image">
        <CoverPicker
          postId={post?.id}
          coverKey={coverKey}
          coverAlt={coverAlt}
          disabled={readOnly || !canUpload}
          onChange={(key, alt) => {
            setValue('coverKey', key, { shouldDirty: true });
            setValue('coverAlt', alt, { shouldDirty: true, shouldValidate: key !== '' });
          }}
        />
      </Form.Item>
      {coverKey !== '' && (
        <Controller
          name="coverAlt"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Cover alt text"
              htmlFor="post-cover-alt"
              validateStatus={errors.coverAlt ? 'error' : ''}
              help={errors.coverAlt?.message}
            >
              <Input
                {...field}
                id="post-cover-alt"
                count={{ show: true, max: LIMITS.coverAlt }}
                aria-invalid={!!errors.coverAlt}
              />
            </Form.Item>
          )}
        />
      )}
      <Controller
        name="youtubeId"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="YouTube video"
            htmlFor="post-youtube"
            validateStatus={errors.youtubeId ? 'error' : ''}
            help={errors.youtubeId?.message ?? 'Optional: the video link or its 11-character id.'}
          >
            <Input {...field} id="post-youtube" style={{ maxWidth: 420 }} aria-invalid={!!errors.youtubeId} />
          </Form.Item>
        )}
      />
      <Controller
        name="repoRef"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Repository tag"
            htmlFor="post-repo-ref"
            validateStatus={errors.repoRef ? 'error' : ''}
            help={errors.repoRef?.message ?? 'Optional: the git tag of the trading repository.'}
          >
            <Input {...field} id="post-repo-ref" style={{ maxWidth: 420 }} aria-invalid={!!errors.repoRef} />
          </Form.Item>
        )}
      />
      <Controller
        name="bodyHtml"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Body"
            validateStatus={errors.bodyHtml ? 'error' : ''}
            help={errors.bodyHtml ? <span id="post-body-help">{errors.bodyHtml.message}</span> : undefined}
          >
            {readOnly ? (
              <RichTextView html={field.value} />
            ) : (
              <LazyRichTextEditor
                value={field.value}
                onChange={field.onChange}
                variant="post"
                label="Body"
                id="post-body"
                invalid={!!errors.bodyHtml}
                describedBy={errors.bodyHtml ? 'post-body-help' : undefined}
                uploadImage={uploadImage}
              />
            )}
          </Form.Item>
        )}
      />
      <Space>
        {!readOnly && (
          <Button type="primary" htmlType="submit" loading={save.isPending}>
            {post ? 'Save' : 'Create draft'}
          </Button>
        )}
        <Link to="/admin/posts">Back to posts</Link>
      </Space>
    </Form>
  );
}

function EditPost({ id }: { id: string }) {
  const post = usePost(id);
  const [loads, setLoads] = useState(0);
  const [dirty, setDirty] = useState(false);

  if (post.isPending) return <PageSpinner />;
  if (post.isError) {
    return (
      <Alert
        type="error"
        role="alert"
        showIcon
        title={post.error instanceof ApiError ? post.error.message : errorMessage(undefined)}
      />
    );
  }
  const data = post.data;
  return (
    <>
      <Typography.Paragraph type="secondary">
        /posts/{data.slug}/ · by {data.author?.displayName ?? SITE_AUTHOR} <ChangeAddressButton post={data} />
      </Typography.Paragraph>
      <Space wrap style={{ marginBottom: 16 }}>
        <SharePreviewButton post={data} unsaved={dirty} />
      </Space>
      <PostWorkflowActions post={data} />
      {data.status === 'DRAFT' && data.reviewComment && (
        <Alert
          type="warning"
          showIcon
          title="Sent back"
          description={<span style={{ whiteSpace: 'pre-wrap' }}>{data.reviewComment}</span>}
          style={{ marginBottom: 16 }}
        />
      )}
      <PostForm
        key={`${data.id}:${loads}`}
        post={data}
        readOnly={isLocked(data.status)}
        onDirtyChange={setDirty}
        onReload={() => void post.refetch().then(() => setLoads((n) => n + 1))}
      />
      <PostRevisionsPanel post={data} onRestored={() => setLoads((n) => n + 1)} />
    </>
  );
}

export function PostEditorPage() {
  const { id } = useParams();
  const title = id ? 'Edit post' : 'New post';
  usePageTitle(title);
  return (
    <div style={{ maxWidth: 880 }}>
      <Typography.Title level={2}>{title}</Typography.Title>
      <Can perm="POST_WRITE" fallback={<Alert type="warning" showIcon title="You may not write posts." />}>
        {id ? <EditPost id={id} /> : <PostForm />}
      </Can>
    </div>
  );
}
