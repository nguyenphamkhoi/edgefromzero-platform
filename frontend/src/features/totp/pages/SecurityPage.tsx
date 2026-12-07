import { Typography } from 'antd';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { TotpSection } from '../components/TotpSection';

/** Security settings; later features (sessions, password, e-mail) add their sections here. */
export function SecurityPage() {
  usePageTitle('Security');
  return (
    <div style={{ maxWidth: 520 }}>
      <Typography.Title level={2}>Security</Typography.Title>
      <TotpSection />
    </div>
  );
}
