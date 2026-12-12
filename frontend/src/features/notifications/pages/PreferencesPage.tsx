import { Alert, Select, Typography } from 'antd';
import { useState } from 'react';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { AutoWatchSetting } from '../../forum/components/AutoWatchSetting';
import { NewsletterSetting } from '../../newsletter/components/NewsletterSetting';
import { DigestFrequency } from '../components/DigestFrequency';
import { useMyNotificationPreferences, useSetNotificationPreference } from '../api';
import { CHANNEL_LABELS, PREFERENCE_TYPE_LABELS } from '../labels';
import type { NotificationChannel, NotificationPreference } from '../types';

/**
 * `/account/preferences`: one row per notification type with a select of its allowed channels, saved on change with a
 * confirmation line. The settings sections below the list belong to other features (Phase 2 plan decision 58).
 */
export function PreferencesPage() {
  usePageTitle('Notification preferences');
  const { data, isPending, isError } = useMyNotificationPreferences();
  const save = useSetNotificationPreference();
  const [saved, setSaved] = useState<string | null>(null);

  function change(row: NotificationPreference, channel: NotificationChannel) {
    setSaved(null);
    save.mutate(
      { type: row.type, channel },
      { onSuccess: (r) => setSaved(`Saved: ${PREFERENCE_TYPE_LABELS[r.type]}: ${CHANNEL_LABELS[r.channel]}.`) },
    );
  }

  const failure = save.error instanceof ApiError ? save.error : undefined;

  return (
    <>
      <Typography.Title level={2}>Notification preferences</Typography.Title>
      <Typography.Paragraph type="secondary" style={{ maxWidth: 720 }}>
        Choose how you hear about each kind of notification. Every email has a link that switches its kind off.
      </Typography.Paragraph>
      {isError && (
        <Alert type="error" showIcon title="Your preferences could not be loaded." style={{ marginBottom: 16 }} />
      )}
      {isPending && <PageSpinner />}
      {data && (
        <section aria-labelledby="notification-channels-heading" style={{ maxWidth: 720 }}>
          <Typography.Title level={3} id="notification-channels-heading">
            Notifications
          </Typography.Title>
          <ul style={{ listStyle: 'none', margin: 0, padding: 0 }}>
            {data.map((row) => {
              const id = `preference-${row.type}`;
              return (
                <li
                  key={row.type}
                  style={{
                    display: 'flex',
                    gap: 16,
                    alignItems: 'center',
                    justifyContent: 'space-between',
                    padding: '8px 0',
                    borderBottom: '1px solid #f0f0f0',
                  }}
                >
                  <label htmlFor={id}>{PREFERENCE_TYPE_LABELS[row.type]}</label>
                  <Select<NotificationChannel>
                    id={id}
                    aria-label={PREFERENCE_TYPE_LABELS[row.type]}
                    value={row.channel}
                    style={{ minWidth: 240 }}
                    disabled={save.isPending}
                    onChange={(channel) => change(row, channel)}
                    options={row.allowedChannels.map((channel) => ({
                      value: channel,
                      label:
                        channel === row.defaultChannel
                          ? `${CHANNEL_LABELS[channel]} (default)`
                          : CHANNEL_LABELS[channel],
                    }))}
                  />
                </li>
              );
            })}
          </ul>
          <div role="status" aria-live="polite" style={{ minHeight: 24, marginTop: 8 }}>
            {saved && <Typography.Text type="success">{saved}</Typography.Text>}
          </div>
          {save.isError && (
            <Alert type="error" role="alert" showIcon title={errorMessage(failure?.code)} style={{ marginTop: 8 }} />
          )}
        </section>
      )}
      {/* Other settings mount here as their own sections (Phase 2 plan decision 58). */}
      <DigestFrequency />
      <NewsletterSetting />
      <AutoWatchSetting />
    </>
  );
}
