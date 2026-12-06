import { Typography } from 'antd';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';

// Placeholder: the registration form arrives with IDN-02.
export function RegisterPage() {
  usePageTitle('Register');
  return <Typography.Title level={2}>Register</Typography.Title>;
}
