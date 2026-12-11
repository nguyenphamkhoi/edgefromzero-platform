import { Alert, Checkbox, Typography } from 'antd';
import { useState } from 'react';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { useMyNewsletterSubscription, useSetMyNewsletterSubscription } from '../api';

/**
 * The member's newsletter setting on `/account/preferences` (NTF-06, Phase 2 plan decision 58): one checkbox, saved on
 * change with the verified address, no confirmation email.
 */
export function NewsletterSetting() {
  const { data, isPending, isError } = useMyNewsletterSubscription();
  const save = useSetMyNewsletterSubscription();
  const [saved, setSaved] = useState<string | null>(null);

  function change(subscribed: boolean) {
    setSaved(null);
    save.mutate(subscribed, {
      onSuccess: (r) =>
        setSaved(r.subscribed ? 'Saved: you get the newsletter.' : 'Saved: you no longer get the newsletter.'),
    });
  }

  const failure = save.error instanceof ApiError ? save.error : undefined;

  return (
    <section aria-labelledby="newsletter-setting-heading" style={{ maxWidth: 720, marginTop: 32 }}>
      <Typography.Title level={3} id="newsletter-setting-heading">
        Newsletter
      </Typography.Title>
      {isError && <Alert type="error" showIcon title="Your newsletter setting could not be loaded." />}
      {!isError && (
        <Checkbox
          checked={data?.subscribed === true}
          disabled={isPending || save.isPending}
          onChange={(e) => change(e.target.checked)}
        >
          Send me the newsletter at my verified email address
        </Checkbox>
      )}
      <div role="status" aria-live="polite" style={{ minHeight: 24, marginTop: 8 }}>
        {saved && <Typography.Text type="success">{saved}</Typography.Text>}
      </div>
      {save.isError && (
        <Alert type="error" role="alert" showIcon title={errorMessage(failure?.code)} style={{ marginTop: 8 }} />
      )}
    </section>
  );
}
