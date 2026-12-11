import { Alert, Divider, Typography } from 'antd';
import { Can } from '../../../../shared/auth/Can';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { IssueForm } from '../components/IssueForm';
import { PostPicker } from '../components/PostPicker';

/** `/admin/newsletter/new` (NTF-07): write a new issue, or start one from a published post. */
export function NewsletterIssueNewPage() {
  usePageTitle('New newsletter issue');
  return (
    <div style={{ maxWidth: 880 }}>
      <Typography.Title level={2}>New newsletter issue</Typography.Title>
      <Can perm="NEWSLETTER_SEND" fallback={<Alert type="warning" showIcon title="You may not send the newsletter." />}>
        <Can perm="POST_PUBLISH">
          <PostPicker />
          <Divider plain>or write it yourself</Divider>
        </Can>
        <IssueForm />
      </Can>
    </div>
  );
}
