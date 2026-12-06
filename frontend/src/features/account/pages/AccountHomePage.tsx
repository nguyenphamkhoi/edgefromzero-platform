import { Typography } from 'antd';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';

export function AccountHomePage() {
  usePageTitle('Account');
  return <Typography.Title level={2}>Your account</Typography.Title>;
}
