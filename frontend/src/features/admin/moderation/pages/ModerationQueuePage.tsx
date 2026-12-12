import { Alert, Tabs, Typography } from 'antd';
import { useSearchParams } from 'react-router-dom';
import { Can } from '../../../../shared/auth/Can';
import { hasPerm, useAuthStore } from '../../../../shared/auth/authStore';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { HiddenTab } from '../components/HiddenTab';
import { MutedTab } from '../components/MutedTab';
import { QueueTab } from '../components/QueueTab';
import { readTab, withParams, type ModerationTab } from '../filters';

function ModerationTabs() {
  const [params, setParams] = useSearchParams();
  const canViewMutes = useAuthStore((s) => hasPerm(s.user, 'SANCTION_VIEW'));
  const requested = readTab(params);
  const active: ModerationTab = requested === 'muted' && !canViewMutes ? 'queue' : requested;

  return (
    <Tabs
      activeKey={active}
      // Only the open tab is mounted: a change in one tab never refetches another's list.
      destroyOnHidden
      onChange={(key) => setParams(withParams(params, { tab: key === 'queue' ? null : key }))}
      items={[
        { key: 'queue', label: 'Queue', children: <QueueTab /> },
        { key: 'hidden', label: 'Hidden', children: <HiddenTab /> },
        ...(canViewMutes ? [{ key: 'muted', label: 'Muted', children: <MutedTab /> }] : []),
      ]}
    />
  );
}

/**
 * ADM-04: `/admin/moderation`, the moderation workspace in three tabs (`?tab=`): FRM-12's queue with filters and bulk
 * dismissal, the hidden content with Restore, and, for holders of `SANCTION_VIEW`, the muted members with Lift mute.
 * The tab and every filter live in the URL query.
 */
export function ModerationQueuePage() {
  usePageTitle('Moderation');
  return (
    <>
      <Typography.Title level={2}>Moderation</Typography.Title>
      <Can
        perm="MODERATION_QUEUE"
        fallback={<Alert type="warning" showIcon title="You may not open the moderation queue." />}
      >
        <ModerationTabs />
      </Can>
    </>
  );
}
