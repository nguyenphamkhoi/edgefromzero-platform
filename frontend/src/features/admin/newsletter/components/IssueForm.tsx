import { Alert, Button, Form, Input, Space } from 'antd';
import { useEffect } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { Link, useNavigate } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { LazyRichTextEditor } from '../../../../shared/richtext/LazyRichTextEditor';
import { useCreateNewsletterIssue, useUpdateNewsletterIssue } from '../api';
import { EMPTY_ISSUE, issueSchema, LIMITS, toFormValues, type IssueFormData, type IssueFormValues } from '../schemas';
import type { NewsletterIssueView } from '../types';
import { IssueErrorAlert } from './IssueErrorAlert';

const FIELDS = ['subject', 'bodyHtml'] as const;
type Field = (typeof FIELDS)[number];

function isField(name: string): name is Field {
  return (FIELDS as readonly string[]).includes(name);
}

interface IssueFormProps {
  /** The draft to edit; without it the form creates a new issue. */
  issue?: NewsletterIssueView;
  /** Loads the newest version of the issue into a fresh form (after `409 CONFLICT`). */
  onReload?: () => void;
  /** Told whether the form holds unsaved changes (Preview, test and send use the saved issue). */
  onDirtyChange?: (dirty: boolean) => void;
}

/** Subject and body of a newsletter issue: creates a draft, or saves a draft with the version that was read. */
export function IssueForm({ issue, onReload, onDirtyChange }: IssueFormProps) {
  const navigate = useNavigate();
  const create = useCreateNewsletterIssue();
  const update = useUpdateNewsletterIssue(issue?.id ?? '');
  const save = issue ? update : create;
  const {
    control,
    handleSubmit,
    reset,
    setError,
    setFocus,
    formState: { errors, isDirty },
  } = useForm<IssueFormValues, unknown, IssueFormData>({
    resolver: zodResolver(issueSchema),
    defaultValues: issue ? toFormValues(issue) : EMPTY_ISSUE,
  });

  useEffect(() => onDirtyChange?.(isDirty), [isDirty, onDirtyChange]);

  useEffect(() => {
    if (errors.subject) setFocus('subject');
  }, [errors, setFocus]);

  function showFieldErrors(error: unknown) {
    if (!(error instanceof ApiError)) return;
    for (const problem of error.fieldErrors) {
      if (isField(problem.field)) setError(problem.field, { message: problem.message });
    }
  }

  function submit(values: IssueFormData) {
    if (issue) {
      update.mutate(
        { subject: values.subject, bodyHtml: values.bodyHtml, version: issue.version },
        { onSuccess: (saved) => reset(toFormValues(saved)), onError: showFieldErrors },
      );
    } else {
      create.mutate(
        { subject: values.subject, bodyHtml: values.bodyHtml },
        {
          onSuccess: (saved) => navigate(`/admin/newsletter/${saved.id}`, { replace: true }),
          onError: showFieldErrors,
        },
      );
    }
  }

  return (
    <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
      {save.isError && <IssueErrorAlert error={save.error} onReload={onReload} />}
      {update.isSuccess && !isDirty && (
        <Alert type="success" role="status" showIcon title="The issue is saved." style={{ marginBottom: 16 }} />
      )}
      <Controller
        name="subject"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Subject"
            htmlFor="newsletter-subject"
            validateStatus={errors.subject ? 'error' : ''}
            help={errors.subject?.message ?? `${LIMITS.subjectMin} to ${LIMITS.subjectMax} characters, plain text.`}
          >
            <Input
              {...field}
              id="newsletter-subject"
              count={{ show: true, max: LIMITS.subjectMax }}
              aria-invalid={!!errors.subject}
            />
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
            help={errors.bodyHtml ? <span id="newsletter-body-help">{errors.bodyHtml.message}</span> : undefined}
          >
            <LazyRichTextEditor
              value={field.value}
              onChange={field.onChange}
              variant="post"
              label="Body"
              id="newsletter-body"
              invalid={!!errors.bodyHtml}
              describedBy={errors.bodyHtml ? 'newsletter-body-help' : undefined}
            />
          </Form.Item>
        )}
      />
      <Space>
        <Button type="primary" htmlType="submit" loading={save.isPending}>
          {issue ? 'Save' : 'Create draft'}
        </Button>
        <Link to="/admin/newsletter">Back to the newsletter</Link>
      </Space>
    </Form>
  );
}
