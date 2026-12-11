import { Alert, Button, Form, Input, Space, Typography } from 'antd';
import { useEffect, useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { Link, useParams } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { PageSpinner } from '../../../../shared/components/PageSpinner';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { LazyRichTextEditor } from '../../../../shared/richtext/LazyRichTextEditor';
import { useSaveSitePage, useSitePageForEdit } from '../api';
import { sitePageSchema, toFormValues, type SitePageFormData, type SitePageFormValues } from '../schemas';
import type { SitePageView } from '../types';

const FIELDS = ['title', 'bodyHtml'] as const;
type Field = (typeof FIELDS)[number];

function isField(name: string): name is Field {
  return (FIELDS as readonly string[]).includes(name);
}

interface SitePageFormProps {
  page: SitePageView;
  /** Loads the newest version of the page into a fresh form (after `409 PAGE_VERSION_CONFLICT`). */
  onReload: () => void;
}

function SitePageForm({ page, onReload }: SitePageFormProps) {
  const save = useSaveSitePage(page.slug);
  const {
    control,
    handleSubmit,
    reset,
    setError,
    setFocus,
    formState: { errors, isDirty },
  } = useForm<SitePageFormValues, unknown, SitePageFormData>({
    resolver: zodResolver(sitePageSchema),
    defaultValues: toFormValues(page),
  });

  useEffect(() => {
    if (errors.title) setFocus('title');
  }, [errors.title, setFocus]);

  function showFieldErrors(error: unknown) {
    if (!(error instanceof ApiError)) return;
    for (const problem of error.fieldErrors) {
      if (isField(problem.field)) setError(problem.field, { message: problem.message });
    }
  }

  function submit(values: SitePageFormData) {
    save.mutate(
      { title: values.title, bodyHtml: values.bodyHtml, version: page.version },
      { onSuccess: (saved) => reset(toFormValues(saved)), onError: showFieldErrors },
    );
  }

  const failure = save.error instanceof ApiError ? save.error : undefined;

  return (
    <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
      {save.isError && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={failure ? failure.message : errorMessage(undefined)}
          action={
            failure?.code === 'PAGE_VERSION_CONFLICT' ? (
              <Button size="small" onClick={onReload}>
                Load the latest version
              </Button>
            ) : undefined
          }
          style={{ marginBottom: 16 }}
        />
      )}
      {save.isSuccess && !isDirty && (
        <Alert type="success" role="status" showIcon title="The page is saved and live." style={{ marginBottom: 16 }} />
      )}
      <Controller
        name="title"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Title"
            htmlFor="site-page-title"
            validateStatus={errors.title ? 'error' : ''}
            help={errors.title?.message}
          >
            <Input id="site-page-title" {...field} aria-invalid={!!errors.title} />
          </Form.Item>
        )}
      />
      <Controller
        name="bodyHtml"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Text"
            validateStatus={errors.bodyHtml ? 'error' : ''}
            help={errors.bodyHtml ? <span id="site-page-body-help">{errors.bodyHtml.message}</span> : undefined}
          >
            <LazyRichTextEditor
              value={field.value}
              onChange={field.onChange}
              variant="post"
              label="Text"
              id="site-page-body"
              invalid={!!errors.bodyHtml}
              describedBy={errors.bodyHtml ? 'site-page-body-help' : undefined}
            />
          </Form.Item>
        )}
      />
      <Space>
        <Button type="primary" htmlType="submit" loading={save.isPending}>
          Save
        </Button>
        <a href={`/${page.slug}/`} target="_blank" rel="noopener noreferrer">
          View the page
        </a>
        <Link to="/admin/pages">Back to pages</Link>
      </Space>
    </Form>
  );
}

function EditSitePage({ slug }: { slug: string }) {
  const page = useSitePageForEdit(slug);
  const [loads, setLoads] = useState(0);

  if (page.isPending) return <PageSpinner />;
  if (page.isError) {
    return (
      <Alert
        type="error"
        role="alert"
        showIcon
        title={page.error instanceof ApiError ? page.error.message : errorMessage(undefined)}
      />
    );
  }
  return (
    <>
      <Typography.Paragraph type="secondary">/{page.data.slug}/</Typography.Paragraph>
      <SitePageForm
        key={`${page.data.slug}:${loads}`}
        page={page.data}
        onReload={() => void page.refetch().then(() => setLoads((n) => n + 1))}
      />
    </>
  );
}

/** `/admin/pages/:slug` (CMS-18): the title and the text of one Site page, with the Post editor. */
export function SitePageEditorPage() {
  const { slug = '' } = useParams();
  usePageTitle('Edit page');
  return (
    <div style={{ maxWidth: 880 }}>
      <Typography.Title level={2}>Edit page</Typography.Title>
      <Can perm="SITE_SETTINGS" fallback={<Alert type="warning" showIcon title="You may not edit the site pages." />}>
        <EditSitePage slug={slug} />
      </Can>
    </div>
  );
}
