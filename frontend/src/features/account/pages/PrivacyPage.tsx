import { Typography } from 'antd';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { ExportSection } from '../../dataexport/components/ExportSection';
import { DeleteAccountSection } from '../components/DeleteAccountSection';

export function PrivacyPage() {
  usePageTitle('Privacy');
  return (
    <>
      <Typography.Title level={2}>Privacy</Typography.Title>
      <ExportSection />
      <DeleteAccountSection />
    </>
  );
}
