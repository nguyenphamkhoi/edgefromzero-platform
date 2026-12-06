import { Typography } from 'antd';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';

// Placeholder: the login form arrives with IDN-03.
export function LoginPage() {
  usePageTitle('Log in');
  return <Typography.Title level={2}>Log in</Typography.Title>;
}
