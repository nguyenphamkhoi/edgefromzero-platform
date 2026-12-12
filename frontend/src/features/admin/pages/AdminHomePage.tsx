import { Typography } from 'antd';
import { Can } from '../../../shared/auth/Can';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { DashboardPage } from '../dashboard/pages/DashboardPage';

export function AdminHomePage() {
  usePageTitle('Admin');
  return (
    <Can perm="DASHBOARD_VIEW" fallback={<Typography.Title level={2}>Administration</Typography.Title>}>
      <DashboardPage />
    </Can>
  );
}
