import { Alert, Radio, Typography } from 'antd';
import { useState } from 'react';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { useMyDigestSettings, useSetMyDigestFrequency } from '../api';
import type { DigestFrequency as Frequency } from '../types';

const FREQUENCY_LABELS: Record<Frequency, string> = {
  DAILY: 'Daily',
  WEEKLY: 'Weekly',
};

/**
 * The digest frequency on `/account/preferences` (NTF-05, Phase 2 plan decision 58): "Daily" or "Weekly", saved on
 * change. The digest holds only the notification types set to "Digest".
 */
export function DigestFrequency() {
  const { data, isPending, isError } = useMyDigestSettings();
  const save = useSetMyDigestFrequency();
  const [saved, setSaved] = useState<string | null>(null);

  function change(frequency: Frequency) {
    setSaved(null);
    save.mutate(
      { frequency },
      {
        onSuccess: (r) =>
          setSaved(
            r.frequency === 'DAILY' ? 'Saved: you get the digest every day.' : 'Saved: you get the digest once a week.',
          ),
      },
    );
  }

  const failure = save.error instanceof ApiError ? save.error : undefined;

  return (
    <section aria-labelledby="digest-frequency-heading" style={{ maxWidth: 720, marginTop: 32 }}>
      <Typography.Title level={3} id="digest-frequency-heading">
        Digest
      </Typography.Title>
      <Typography.Paragraph type="secondary" id="digest-frequency-note">
        The digest email holds only the notification types set to &quot;In the app and in the digest&quot; above, and
        new blog posts when &quot;New blog posts&quot; is set to the digest. Nothing is sent when there is nothing new.
      </Typography.Paragraph>
      {isError && <Alert type="error" showIcon title="Your digest setting could not be loaded." />}
      {!isError && (
        <Radio.Group
          aria-labelledby="digest-frequency-heading"
          aria-describedby="digest-frequency-note"
          value={data?.frequency}
          disabled={isPending || save.isPending}
          onChange={(e) => change(e.target.value as Frequency)}
          options={(Object.keys(FREQUENCY_LABELS) as Frequency[]).map((value) => ({
            value,
            label: FREQUENCY_LABELS[value],
          }))}
        />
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
