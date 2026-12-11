import { Alert, Button, Form, Select, Space, Typography } from 'antd';
import { useRef } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { hasPerm, useAuthStore } from '../../../shared/auth/authStore';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import { zodResolver } from '../../../shared/forms/zodResolver';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { honeypotField } from '../antiSpam';
import { useForumCategories, useForumTags, useStartThread } from '../api';
import { Honeypot } from '../components/Honeypot';
import { ThreadFields } from '../components/ThreadFields';
import { useComposerAids } from '../components/useComposerAids';
import { threadSchema, toTagIds, type ThreadFormData, type ThreadFormValues } from '../schemas';
import { threadPath } from '../threadRules';
import type { ForumCategory } from '../types';

function ThreadComposer({ categories, initial }: { categories: ForumCategory[]; initial: ForumCategory | undefined }) {
  const navigate = useNavigate();
  const start = useStartThread();
  const tags = useForumTags();
  const honeypot = useRef<HTMLInputElement>(null);
  const aids = useComposerAids();
  const {
    control,
    handleSubmit,
    setError,
    formState: { errors },
  } = useForm<ThreadFormValues, unknown, ThreadFormData>({
    resolver: zodResolver(threadSchema),
    defaultValues: { categoryId: initial?.id ?? '', title: '', bodyHtml: '', tags: [] },
  });

  function submit({ tags: slugs, ...values }: ThreadFormData) {
    const tagIds = toTagIds(slugs, tags.data ?? []);
    start.mutate(
      { ...(tagIds.length > 0 ? { ...values, tagIds } : values), ...honeypotField(honeypot) },
      {
        // A thread that waits for a Moderator opens with its "waiting for a Moderator" notice (FRM-14).
        onSuccess: (started) => navigate(threadPath(started.number, started.slug)),
        onError: (error) => {
          if (!(error instanceof ApiError)) return;
          for (const problem of error.fieldErrors) {
            if (problem.field === 'title' || problem.field === 'bodyHtml' || problem.field === 'categoryId') {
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
    <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
      {start.error && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={start.error instanceof ApiError ? start.error.message : errorMessage(undefined)}
          style={{ marginBottom: 16 }}
        />
      )}
      <Controller
        name="categoryId"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Category"
            htmlFor="thread-new-category"
            validateStatus={errors.categoryId ? 'error' : ''}
            help={errors.categoryId?.message}
          >
            <Select
              id="thread-new-category"
              value={field.value || undefined}
              onChange={field.onChange}
              onBlur={field.onBlur}
              placeholder="Choose a category"
              options={categories.map((category) => ({ value: category.id, label: category.name }))}
              aria-invalid={!!errors.categoryId}
              style={{ maxWidth: 360 }}
            />
          </Form.Item>
        )}
      />
      <ThreadFields
        control={control}
        errors={errors}
        idPrefix="thread-new"
        uploadImage={aids.uploadImage}
        showLinkHint={aids.linkHint}
      />
      <Honeypot id="thread-new-website" inputRef={honeypot} />
      <Space>
        <Button type="primary" htmlType="submit" loading={start.isPending}>
          Post thread
        </Button>
        <Link to={initial ? `/forum/c/${initial.slug}` : '/forum'}>Cancel</Link>
      </Space>
    </Form>
  );
}

/** FRM-03: `/forum/new?category=<slug>`, the composer (route group `forum-write`, behind `RequireAuth`). */
export function NewThreadPage() {
  usePageTitle('New thread');
  const [params] = useSearchParams();
  const user = useAuthStore((s) => s.user);
  const { data, isPending, isError, error } = useForumCategories();
  const moderator = hasPerm(user, 'FORUM_MODERATE');
  // Staff-only Categories are offered to moderators only; the backend answers CATEGORY_STAFF_ONLY otherwise.
  const open = (data ?? []).filter((category) => moderator || category.whoCanStart !== 'STAFF');
  const initial = open.find((category) => category.slug === params.get('category'));

  return (
    <>
      <Typography.Title level={2}>New thread</Typography.Title>
      {isPending && <PageSpinner />}
      {isError && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={error instanceof ApiError ? error.message : errorMessage(undefined)}
        />
      )}
      {data && !hasPerm(user, 'FORUM_PARTICIPATE') && (
        <Alert type="info" showIcon title="Verify your email address to start threads in the forum." />
      )}
      {data && hasPerm(user, 'FORUM_PARTICIPATE') && <ThreadComposer categories={open} initial={initial} />}
    </>
  );
}
