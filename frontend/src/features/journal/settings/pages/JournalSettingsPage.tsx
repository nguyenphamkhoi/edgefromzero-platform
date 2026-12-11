import { Alert, Button, Divider, Form, Input, Spin, Switch, Typography } from 'antd';
import { useEffect } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { useJournalSettings, useSaveJournalSettings } from '../api';
import { settingsSchema, toSettingsFormValues, toSettingsRequest, type SettingsFormValues } from '../schemas';
import type { JournalSettings } from '../types';

function problem(error: unknown): string {
  return error instanceof ApiError ? error.message : errorMessage(undefined);
}

const NUMBERS: { name: 'minutesAfterLoss' | 'maxTradesPerDay'; label: string; extra: string }[] = [
  {
    name: 'minutesAfterLoss',
    label: 'Minutes after a loss',
    extra: 'A trade entered sooner than this after a losing trade gets a rule alert. 0 turns this alert off.',
  },
  {
    name: 'maxTradesPerDay',
    label: 'Trades per day',
    extra:
      "A trade entered after this many on the same day (in your profile's time zone; planned and cancelled trades do not count) gets a rule alert. 0 turns this alert off.",
  },
];

function SettingsForm({ settings }: { settings: JournalSettings }) {
  const save = useSaveJournalSettings();
  const {
    control,
    handleSubmit,
    setError,
    formState: { errors },
  } = useForm<SettingsFormValues>({
    resolver: zodResolver(settingsSchema),
    defaultValues: toSettingsFormValues(settings),
  });

  useEffect(() => {
    if (!(save.error instanceof ApiError)) return;
    for (const issue of save.error.fieldErrors) {
      if (issue.field === 'minutesAfterLoss' || issue.field === 'maxTradesPerDay') {
        setError(issue.field, { message: issue.message });
      }
    }
  }, [save.error, setError]);

  return (
    <Form
      layout="vertical"
      noValidate
      onSubmitCapture={(e) => void handleSubmit((values) => save.mutate(toSettingsRequest(values)))(e)}
      style={{ maxWidth: 560 }}
    >
      {save.error !== null && (
        <Alert type="error" role="alert" showIcon title={problem(save.error)} style={{ marginBottom: 16 }} />
      )}
      {save.isSuccess && (
        <Alert type="success" role="status" showIcon title="Settings saved." style={{ marginBottom: 16 }} />
      )}
      <Controller
        name="requirePlan"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Require a plan"
            htmlFor="settings-require-plan"
            extra="A planned trade opens, and a trade is entered as open, only with a complete plan: a thesis, an invalidation and a confidence."
          >
            <Switch id="settings-require-plan" checked={field.value} onChange={(checked) => field.onChange(checked)} />
          </Form.Item>
        )}
      />
      <Divider titlePlacement="start">Rule alerts</Divider>
      <Typography.Paragraph type="secondary">
        Limits you set on yourself. A trade is checked once, when it gets its entry (opened, entered as open or closed,
        or imported), against your trades on every account: a trade entered against a limit is flagged, and you get an
        alert in the bell when its entry is less than a day old. A change applies to trades entered from then on.
      </Typography.Paragraph>
      {NUMBERS.map(({ name, label, extra }) => (
        <Controller
          key={name}
          name={name}
          control={control}
          render={({ field }) => (
            <Form.Item
              label={label}
              htmlFor={`settings-${name}`}
              validateStatus={errors[name] ? 'error' : ''}
              help={errors[name]?.message}
              extra={extra}
            >
              <Input
                {...field}
                id={`settings-${name}`}
                inputMode="numeric"
                aria-invalid={!!errors[name]}
                style={{ maxWidth: 160 }}
              />
            </Form.Item>
          )}
        />
      ))}
      <Button type="primary" htmlType="submit" loading={save.isPending}>
        Save settings
      </Button>
    </Form>
  );
}

/** JRN-05: `/journal/settings`, the member's journal settings (decision 16). */
export function JournalSettingsPage() {
  usePageTitle('Journal settings');
  const settings = useJournalSettings();
  return (
    <>
      <Typography.Title level={2}>Settings</Typography.Title>
      {settings.error ? (
        <Alert type="error" role="alert" showIcon title={problem(settings.error)} />
      ) : settings.isPending ? (
        <Spin />
      ) : (
        <SettingsForm settings={settings.data} />
      )}
    </>
  );
}
