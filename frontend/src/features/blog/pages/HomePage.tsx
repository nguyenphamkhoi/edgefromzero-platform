import { Typography } from 'antd';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';

export function HomePage() {
  usePageTitle('Home');
  return (
    <>
      <Typography.Title level={2}>EdgeFromZero</Typography.Title>
      <Typography.Paragraph>The blog moves here in Phase 2.</Typography.Paragraph>
    </>
  );
}
