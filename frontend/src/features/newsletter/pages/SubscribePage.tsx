import { Typography } from 'antd';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { SubscribeForm } from '../components/SubscribeForm';

/** `/subscribe/`: the newsletter form with a double opt-in (NTF-06). */
export function SubscribePage() {
  usePageTitle('Subscribe to the newsletter');
  return (
    <div style={{ maxWidth: 480, margin: '0 auto' }}>
      <Typography.Title level={2}>Subscribe to the newsletter</Typography.Title>
      <Typography.Paragraph>
        Get new posts by email. We send you a link to confirm your address first, and every newsletter has a link to
        unsubscribe.
      </Typography.Paragraph>
      <SubscribeForm />
    </div>
  );
}
