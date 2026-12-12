import { Alert, Skeleton, Space, Tag, Typography } from 'antd';
import { Link, useParams } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { Can } from '../../../../shared/auth/Can';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { useUserDetail } from '../api';
import { TrustLevelCard } from '../components/TrustLevelCard';
import { UserTabs } from '../components/UserTabs';
import { formatTime } from '../format';

function UserDetailContent({ id }: { id: string }) {
  const { data: user, isPending, error } = useUserDetail(id);
  usePageTitle(user?.handle ? `@${user.handle}` : 'User');

  if (isPending && !error) return <Skeleton active />;
  if (error || !user) {
    return (
      <Alert
        type="error"
        showIcon
        title={error instanceof ApiError ? error.message : 'The account could not be loaded.'}
      />
    );
  }
  return (
    <>
      <Typography.Title level={2} style={{ marginBottom: 4 }}>
        {user.handle ? `@${user.handle}` : '(deleted account)'}
      </Typography.Title>
      <Space wrap style={{ marginBottom: 8 }}>
        <Tag>{user.status}</Tag>
        {user.banned && <Tag color="red">BANNED</Tag>}
        {user.muted && <Tag color="orange">MUTED</Tag>}
      </Space>
      <Typography.Paragraph type="secondary">
        {user.displayName} · {user.email} · joined {formatTime(user.createdAt)}
        {user.lastLoginAt ? ` · last login ${formatTime(user.lastLoginAt)}` : ''}
      </Typography.Paragraph>
      <TrustLevelCard user={user} />
      <UserTabs user={user} />
    </>
  );
}

export function UserDetailPage() {
  const { id = '' } = useParams();
  return (
    <>
      <Typography.Paragraph>
        <Link to="/admin/users">Back to users</Link>
      </Typography.Paragraph>
      <Can perm="USER_MANAGE" fallback={<Alert type="warning" showIcon title="You may not manage users." />}>
        <UserDetailContent id={id} />
      </Can>
    </>
  );
}
