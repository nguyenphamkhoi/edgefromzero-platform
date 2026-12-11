import { Alert, Button, Descriptions, Divider, Space, Typography } from 'antd';
import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { PageSpinner } from '../../../../shared/components/PageSpinner';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { RichTextView } from '../../../../shared/richtext/RichTextView';
import { useNewsletterIssue, useSendNewsletterTest } from '../api';
import { IssueErrorAlert } from '../components/IssueErrorAlert';
import { IssueForm } from '../components/IssueForm';
import { IssuePreview } from '../components/IssuePreview';
import { IssueProgress } from '../components/IssueProgress';
import { IssueStatusTag } from '../components/IssueStatusTag';
import { SendConfirmDialog } from '../components/SendConfirmDialog';
import { localTime, type NewsletterIssueView } from '../types';

/** The progress of a send: "n of m sent", the failed count, and when it started and finished. */
function SendProgress({ issue }: { issue: NewsletterIssueView }) {
  return (
    <section aria-labelledby="newsletter-progress" style={{ marginBottom: 24 }}>
      <Typography.Title level={4} id="newsletter-progress">
        {issue.status === 'SENDING' ? 'Sending' : 'Sent'}
      </Typography.Title>
      <IssueProgress
        sentCount={issue.sentCount}
        recipientCount={issue.recipientCount}
        failedCount={issue.failedCount}
      />
      <Descriptions size="small" column={1} style={{ marginTop: 12 }}>
        <Descriptions.Item label="Recipients">{issue.recipientCount}</Descriptions.Item>
        {issue.startedAt && <Descriptions.Item label="Started">{localTime(issue.startedAt)}</Descriptions.Item>}
        {issue.status === 'SENT' && issue.finishedAt && (
          <Descriptions.Item label="Finished">{localTime(issue.finishedAt)}</Descriptions.Item>
        )}
      </Descriptions>
    </section>
  );
}

function IssueDetail({ id }: { id: string }) {
  const issue = useNewsletterIssue(id);
  const test = useSendNewsletterTest(id);
  const [loads, setLoads] = useState(0);
  const [dirty, setDirty] = useState(false);
  const [previewing, setPreviewing] = useState(false);
  const [confirming, setConfirming] = useState(false);
  const [started, setStarted] = useState<NewsletterIssueView | null>(null);

  if (issue.isPending) return <PageSpinner />;
  if (issue.isError) {
    return (
      <Alert
        type="error"
        role="alert"
        showIcon
        title={issue.error instanceof ApiError ? issue.error.message : errorMessage(undefined)}
      />
    );
  }
  const data = issue.data;
  const isDraft = data.status === 'DRAFT';

  return (
    <>
      <Space style={{ marginBottom: 16 }}>
        <IssueStatusTag status={data.status} />
        <Typography.Text type="secondary">Created {localTime(data.createdAt)}</Typography.Text>
      </Space>
      {started && (
        <Alert
          type="success"
          role="status"
          showIcon
          title={`The send has started: ${started.recipientCount} confirmed subscribers get this issue.`}
          style={{ marginBottom: 16 }}
        />
      )}
      {!isDraft && <SendProgress issue={data} />}
      {isDraft ? (
        <IssueForm
          key={`${data.id}:${loads}`}
          issue={data}
          onDirtyChange={setDirty}
          onReload={() => void issue.refetch().then(() => setLoads((n) => n + 1))}
        />
      ) : (
        <section aria-labelledby="newsletter-content">
          <Typography.Title level={4} id="newsletter-content">
            {data.subject}
          </Typography.Title>
          <RichTextView html={data.bodyHtml} />
          <Link to="/admin/newsletter">Back to the newsletter</Link>
        </section>
      )}
      <Divider />
      {dirty && (
        <Typography.Paragraph type="secondary">
          Preview, test and send use the saved issue. Save your changes first.
        </Typography.Paragraph>
      )}
      <IssueErrorAlert error={test.error} />
      {test.isSuccess && (
        <Alert type="success" role="status" showIcon title="Test sent to your address" style={{ marginBottom: 16 }} />
      )}
      <Space wrap>
        <Button onClick={() => setPreviewing((shown) => !shown)} disabled={dirty} aria-expanded={previewing}>
          {previewing ? 'Hide preview' : 'Preview'}
        </Button>
        <Button onClick={() => test.mutate()} loading={test.isPending} disabled={dirty}>
          Send a test to me
        </Button>
        {isDraft && (
          <Button type="primary" onClick={() => setConfirming(true)} disabled={dirty}>
            Send to subscribers
          </Button>
        )}
      </Space>
      {previewing && !dirty && (
        <div style={{ marginTop: 24 }}>
          <IssuePreview issueId={data.id} />
        </div>
      )}
      <SendConfirmDialog
        issue={data}
        open={confirming}
        onClose={() => setConfirming(false)}
        onSent={(sent) => {
          test.reset();
          setStarted(sent);
        }}
      />
    </>
  );
}

/** `/admin/newsletter/:id` (NTF-07): edit a draft, preview it, send a test, send it; the progress of a send. */
export function NewsletterIssuePage() {
  const { id = '' } = useParams();
  usePageTitle('Newsletter issue');
  return (
    <div style={{ maxWidth: 880 }}>
      <Typography.Title level={2}>Newsletter issue</Typography.Title>
      <Can perm="NEWSLETTER_SEND" fallback={<Alert type="warning" showIcon title="You may not send the newsletter." />}>
        <IssueDetail id={id} />
      </Can>
    </div>
  );
}
