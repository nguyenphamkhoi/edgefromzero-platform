import { Alert, Checkbox, Typography } from 'antd';
import { useState } from 'react';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { useMyForumSettings, useSetMyForumSettings } from '../api';

/**
 * The account's Auto-watch setting on `/account/preferences` (FRM-10, Phase 2 plan decision 58): one checkbox, on by
 * default, saved on change.
 */
export function AutoWatchSetting() {
  const { data, isPending, isError } = useMyForumSettings();
  const save = useSetMyForumSettings();
  const [saved, setSaved] = useState<string | null>(null);

  function change(autoWatch: boolean) {
    setSaved(null);
    save.mutate(
      { autoWatch },
      {
        onSuccess: (r) =>
          setSaved(
            r.autoWatch
              ? 'Saved: you watch the threads you start or reply to.'
              : 'Saved: threads you start or reply to are no longer watched for you.',
          ),
      },
    );
  }

  const failure = save.error instanceof ApiError ? save.error : undefined;

  return (
    <section aria-labelledby="forum-setting-heading" style={{ maxWidth: 720, marginTop: 32 }}>
      <Typography.Title level={3} id="forum-setting-heading">
        Forum
      </Typography.Title>
      {isError && <Alert type="error" showIcon title="Your forum setting could not be loaded." />}
      {!isError && (
        <Checkbox
          checked={data?.autoWatch === true}
          disabled={isPending || save.isPending}
          onChange={(e) => change(e.target.checked)}
        >
          Watch the threads I start or reply to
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
