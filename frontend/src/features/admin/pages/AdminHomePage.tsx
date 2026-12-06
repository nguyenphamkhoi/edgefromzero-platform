import { Typography } from 'antd';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';

export function AdminHomePage() {
  usePageTitle('Admin');
  return <Typography.Title level={2}>Administration</Typography.Title>;
}
