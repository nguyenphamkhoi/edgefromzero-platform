import { Alert, Badge, Space, Tabs, Typography } from 'antd';
import { Can } from '../../../../shared/auth/Can';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { useDeadLetters, useDeliveries } from '../api';
import { DeadLettersTab } from '../components/DeadLettersTab';
import { FailedEmailsTab } from '../components/FailedEmailsTab';

function TabLabel({ label, count }: { label: string; count: number | undefined }) {
  return (
    <Space size={6}>
      {label}
      <Badge count={count ?? 0} overflowCount={999} showZero={false} />
    </Space>
  );
}

function EmailHealthContent() {
  // The badges count the default lists: failed emails and Dead letters still dead.
  const failed = useDeliveries({ status: 'FAILED', page: 0, size: 1 });
  const dead = useDeadLetters({ status: 'DEAD', page: 0, size: 1 });
  return (
    <Tabs
      items={[
        {
          key: 'emails',
          label: <TabLabel label="Failed emails" count={failed.data?.total} />,
          children: <FailedEmailsTab />,
        },
        {
          key: 'dead-letters',
          label: <TabLabel label="Dead letters" count={dead.data?.total} />,
          children: <DeadLettersTab />,
        },
      ]}
    />
  );
}

/** ADM-06: failed email deliveries and the Dead letters of all six modules, for Administrators. */
export function EmailHealthPage() {
  usePageTitle('Email and events');
  return (
    <>
      <Typography.Title level={2}>Email and events</Typography.Title>
      <Can
        perm="EMAIL_HEALTH"
        fallback={<Alert type="warning" showIcon title="You may not see email and event health." />}
      >
        <EmailHealthContent />
      </Can>
    </>
  );
}
