import { Typography } from 'antd';
import { PageSpinner } from '../../../../shared/components/PageSpinner';
import { useNewsletterIssuePreview } from '../api';
import { IssueErrorAlert } from './IssueErrorAlert';

/**
 * The saved issue as a Subscriber gets it: the subject as text, the HTML in a sandboxed frame (no scripts, no same
 * origin, no forms) and the text version in a `<pre>`.
 */
export function IssuePreview({ issueId }: { issueId: string }) {
  const preview = useNewsletterIssuePreview(issueId);
  if (preview.isPending) return <PageSpinner />;
  if (preview.isError) return <IssueErrorAlert error={preview.error} />;
  return (
    <section aria-labelledby="newsletter-preview">
      <Typography.Title level={4} id="newsletter-preview">
        Preview
      </Typography.Title>
      <Typography.Paragraph>
        <Typography.Text strong>Subject: </Typography.Text>
        <span data-testid="preview-subject">{preview.data.subject}</span>
      </Typography.Paragraph>
      <iframe
        sandbox=""
        srcDoc={preview.data.html}
        title="HTML preview"
        style={{ width: '100%', height: 480, border: '1px solid #d9d9d9', background: '#fff' }}
      />
      <Typography.Title level={5}>Text version</Typography.Title>
      <pre aria-label="Text preview" style={{ whiteSpace: 'pre-wrap', border: '1px solid #d9d9d9', padding: 12 }}>
        {preview.data.text}
      </pre>
    </section>
  );
}
