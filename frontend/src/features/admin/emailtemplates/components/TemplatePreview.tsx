import { Typography } from 'antd';
import type { EmailTemplatePreview } from '../types';

/**
 * The rendered preview: the subject as text, the HTML in a sandboxed frame (no scripts, no same origin, no forms) and the
 * text body in a `<pre>`.
 */
export function TemplatePreview({ preview }: { preview: EmailTemplatePreview }) {
  return (
    <section aria-labelledby="email-template-preview">
      <Typography.Title level={4} id="email-template-preview">
        Preview
      </Typography.Title>
      <Typography.Paragraph>
        <Typography.Text strong>Subject: </Typography.Text>
        <span data-testid="preview-subject">{preview.subject}</span>
      </Typography.Paragraph>
      <iframe
        sandbox=""
        srcDoc={preview.html}
        title="HTML preview"
        style={{ width: '100%', height: 400, border: '1px solid #d9d9d9', background: '#fff' }}
      />
      <Typography.Title level={5}>Text version</Typography.Title>
      <pre aria-label="Text preview" style={{ whiteSpace: 'pre-wrap', border: '1px solid #d9d9d9', padding: 12 }}>
        {preview.text}
      </pre>
    </section>
  );
}
