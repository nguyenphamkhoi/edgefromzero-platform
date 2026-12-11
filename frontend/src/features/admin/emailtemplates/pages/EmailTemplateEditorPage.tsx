import { Alert, Button, Col, Form, Row, Space, Typography } from 'antd';
import { useEffect, useState } from 'react';
import { useForm } from 'react-hook-form';
import { Link, useParams } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { PageSpinner } from '../../../../shared/components/PageSpinner';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { useEmailTemplate, usePreviewEmailTemplate, useSaveEmailTemplate } from '../api';
import { TemplateErrorAlert } from '../components/TemplateErrorAlert';
import { TemplatePreview } from '../components/TemplatePreview';
import { UnsavedChangesGuard } from '../components/UnsavedChangesGuard';
import { VariableList } from '../components/VariableList';
import {
  emailTemplateSchema,
  placeholder,
  toFormValues,
  type EmailTemplateFormData,
  type EmailTemplateFormValues,
} from '../schemas';
import type { EmailTemplateView } from '../types';

const FIELDS = ['subject', 'bodyHtml', 'bodyText'] as const;
type Field = (typeof FIELDS)[number];

function isField(name: string): name is Field {
  return (FIELDS as readonly string[]).includes(name);
}

function fieldId(field: Field): string {
  return `email-template-${field}`;
}

const fieldStyle = { width: '100%', padding: '4px 11px', border: '1px solid #d9d9d9', borderRadius: 6 } as const;
const bodyStyle = { ...fieldStyle, fontFamily: 'monospace', resize: 'vertical' } as const;

interface EmailTemplateFormProps {
  template: EmailTemplateView;
  /** Loads the newest version of the template into a fresh form (after `409 TEMPLATE_VERSION_CONFLICT`). */
  onReload: () => void;
}

function EmailTemplateForm({ template, onReload }: EmailTemplateFormProps) {
  const save = useSaveEmailTemplate(template.code);
  const preview = usePreviewEmailTemplate(template.code);
  // The field Insert writes into: the one that last had focus (the HTML body until another gets it).
  const [target, setTarget] = useState<Field>('bodyHtml');
  const {
    register,
    handleSubmit,
    reset,
    setError,
    setFocus,
    setValue,
    formState: { errors, isDirty },
  } = useForm<EmailTemplateFormValues, unknown, EmailTemplateFormData>({
    resolver: zodResolver(emailTemplateSchema),
    defaultValues: toFormValues(template),
  });

  useEffect(() => {
    const first = FIELDS.find((field) => errors[field]);
    if (first) setFocus(first);
  }, [errors, setFocus]);

  /** Registers a field and makes it the Insert target when it gets focus. */
  function bind(field: Field) {
    return {
      ...register(field),
      id: fieldId(field),
      'aria-invalid': !!errors[field],
      'aria-describedby': errors[field] ? `${fieldId(field)}-help` : undefined,
      onFocus: () => setTarget(field),
    };
  }

  function insert(variable: string) {
    const field = target;
    const element = document.getElementById(fieldId(field));
    if (!(element instanceof HTMLInputElement || element instanceof HTMLTextAreaElement)) return;
    const text = placeholder(variable);
    const start = element.selectionStart ?? element.value.length;
    const end = element.selectionEnd ?? start;
    setValue(field, element.value.slice(0, start) + text + element.value.slice(end), {
      shouldDirty: true,
      shouldValidate: !!errors[field],
    });
    element.focus();
    const caret = start + text.length;
    element.setSelectionRange(caret, caret);
  }

  function showFieldErrors(error: unknown) {
    if (!(error instanceof ApiError)) return;
    for (const problem of error.fieldErrors) {
      if (isField(problem.field)) setError(problem.field, { message: problem.message });
    }
  }

  function submit(values: EmailTemplateFormData) {
    preview.reset();
    save.mutate(
      { subject: values.subject, bodyHtml: values.bodyHtml, bodyText: values.bodyText, version: template.version },
      { onSuccess: (saved) => reset(toFormValues(saved)), onError: showFieldErrors },
    );
  }

  function showPreview(values: EmailTemplateFormData) {
    save.reset();
    preview.mutate(
      { subject: values.subject, bodyHtml: values.bodyHtml, bodyText: values.bodyText },
      { onError: showFieldErrors },
    );
  }

  function help(field: Field) {
    const message = errors[field]?.message;
    return message ? <span id={`${fieldId(field)}-help`}>{message}</span> : undefined;
  }

  return (
    <Row gutter={24}>
      <Col xs={24} lg={16}>
        <UnsavedChangesGuard when={isDirty} />
        <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
          {save.isError && <TemplateErrorAlert error={save.error} onReload={onReload} />}
          {preview.isError && <TemplateErrorAlert error={preview.error} />}
          {save.isSuccess && !isDirty && (
            <Alert
              type="success"
              role="status"
              showIcon
              title="The template is saved. The next email uses it."
              style={{ marginBottom: 16 }}
            />
          )}
          <Form.Item
            label="Subject"
            htmlFor="email-template-subject"
            validateStatus={errors.subject ? 'error' : ''}
            help={help('subject')}
          >
            <input type="text" style={fieldStyle} {...bind('subject')} />
          </Form.Item>
          <Form.Item
            label="HTML body"
            htmlFor="email-template-bodyHtml"
            validateStatus={errors.bodyHtml ? 'error' : ''}
            help={help('bodyHtml')}
          >
            <textarea rows={16} style={bodyStyle} spellCheck={false} {...bind('bodyHtml')} />
          </Form.Item>
          <Form.Item
            label="Text body"
            htmlFor="email-template-bodyText"
            validateStatus={errors.bodyText ? 'error' : ''}
            help={help('bodyText')}
          >
            <textarea rows={10} style={bodyStyle} spellCheck={false} {...bind('bodyText')} />
          </Form.Item>
          <Space wrap>
            <Button type="primary" htmlType="submit" loading={save.isPending}>
              Save
            </Button>
            <Button onClick={() => void handleSubmit(showPreview)()} loading={preview.isPending}>
              Preview
            </Button>
            <Link to="/admin/email-templates">Back to email templates</Link>
          </Space>
        </Form>
        {preview.isSuccess && (
          <div style={{ marginTop: 24 }}>
            <TemplatePreview preview={preview.data} />
          </div>
        )}
      </Col>
      <Col xs={24} lg={8}>
        <VariableList variables={template.variables} onInsert={insert} />
      </Col>
    </Row>
  );
}

function EditEmailTemplate({ code }: { code: string }) {
  const template = useEmailTemplate(code);
  const [loads, setLoads] = useState(0);

  if (template.isPending) return <PageSpinner />;
  if (template.isError) {
    return (
      <Alert
        type="error"
        role="alert"
        showIcon
        title={template.error instanceof ApiError ? template.error.message : errorMessage(undefined)}
      />
    );
  }
  return (
    <>
      <Typography.Paragraph type="secondary">
        <Typography.Text code>{template.data.code}</Typography.Text>
      </Typography.Paragraph>
      <EmailTemplateForm
        key={`${template.data.code}:${loads}`}
        template={template.data}
        onReload={() => void template.refetch().then(() => setLoads((n) => n + 1))}
      />
    </>
  );
}

/** `/admin/email-templates/:code` (NTF-08): subject, HTML and text of one template, with Insert, Preview and Save. */
export function EmailTemplateEditorPage() {
  const { code = '' } = useParams();
  usePageTitle('Edit email template');
  return (
    <div style={{ maxWidth: 1200 }}>
      <Typography.Title level={2}>Edit email template</Typography.Title>
      <Can
        perm="TEMPLATE_EDIT"
        fallback={<Alert type="warning" showIcon title="You may not edit the email templates." />}
      >
        <EditEmailTemplate code={code} />
      </Can>
    </div>
  );
}
