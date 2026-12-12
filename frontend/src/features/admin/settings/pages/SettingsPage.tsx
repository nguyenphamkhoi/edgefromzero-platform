import { Alert, Button, Form, Tabs, Typography } from 'antd';
import { useMemo, useState } from 'react';
import { get, useForm, type FieldErrors } from 'react-hook-form';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { PageSpinner } from '../../../../shared/components/PageSpinner';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { useSiteSettings, useUpdateSiteSettings } from '../api';
import { SettingField } from '../components/SettingField';
import {
  changedValues,
  fieldMessage,
  settingMeta,
  SETTINGS,
  settingsSchema,
  toFormValues,
  type SettingMeta,
  type SettingsFormData,
  type SettingsFormValues,
} from '../schemas';
import { GROUP_LABELS, type SettingGroup, type SettingView } from '../types';

const GROUPS = Object.keys(GROUP_LABELS) as SettingGroup[];

type Notice = 'saved' | 'unchanged' | null;

function SettingsForm({ settings }: { settings: readonly SettingView[] }) {
  const save = useUpdateSiteSettings();
  const resetOne = useUpdateSiteSettings();
  const [tab, setTab] = useState<SettingGroup>('SITE');
  const [notice, setNotice] = useState<Notice>(null);
  const values = useMemo(() => toFormValues(settings), [settings]);
  const byKey = useMemo(() => new Map(settings.map((s) => [s.key, s])), [settings]);
  // A reload after a save or a reset keeps what the Administrator is still editing on other fields.
  const { control, handleSubmit, setError, clearErrors, reset, resetField } = useForm<
    SettingsFormValues,
    unknown,
    SettingsFormData
  >({
    resolver: zodResolver(settingsSchema),
    values,
    resetOptions: { keepDirtyValues: true },
  });

  function showFirstInvalidTab(errors: FieldErrors<SettingsFormValues>) {
    const first = SETTINGS.find((meta) => get(errors, meta.key) !== undefined);
    if (first) setTab(first.group);
  }

  /** `SETTING_INVALID` names the rejected key in `errors[0].field`: show it on that field and open its tab. */
  function showServerError(error: unknown) {
    if (!(error instanceof ApiError) || error.code !== 'SETTING_INVALID') return;
    const problem = error.fieldErrors[0];
    const meta = problem ? settingMeta(problem.field) : undefined;
    if (!problem || !meta) return;
    setError(meta.key, { message: fieldMessage(problem.field, problem.message) });
    setTab(meta.group);
  }

  function submit(data: SettingsFormData) {
    setNotice(null);
    save.reset();
    const changed = changedValues(data, settings);
    if (Object.keys(changed).length === 0) {
      setNotice('unchanged');
      return;
    }
    save.mutate(
      { values: changed },
      {
        onSuccess: (saved) => {
          reset(toFormValues(saved.settings));
          setNotice('saved');
        },
        onError: showServerError,
      },
    );
  }

  function resetToDefault(meta: SettingMeta) {
    setNotice(null);
    resetOne.mutate(
      { values: { [meta.key]: null } },
      {
        onSuccess: () => {
          clearErrors(meta.key);
          // Back to the reloaded value, which is the default now.
          resetField(meta.key);
        },
      },
    );
  }

  const failure = save.error ?? resetOne.error;
  const resettingKey = resetOne.isPending ? Object.keys(resetOne.variables?.values ?? {})[0] : undefined;

  return (
    <Form
      layout="vertical"
      noValidate
      onSubmitCapture={(e) => void handleSubmit(submit, showFirstInvalidTab)(e)}
      style={{ maxWidth: 720 }}
    >
      {failure && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={failure instanceof ApiError ? failure.message : errorMessage(undefined)}
          style={{ marginBottom: 16 }}
        />
      )}
      {notice === 'saved' && (
        <Alert type="success" role="status" showIcon title="The settings are saved." style={{ marginBottom: 16 }} />
      )}
      {notice === 'unchanged' && (
        <Alert type="info" role="status" showIcon title="Nothing has changed." style={{ marginBottom: 16 }} />
      )}
      <Tabs
        activeKey={tab}
        onChange={(key) => setTab(key as SettingGroup)}
        items={GROUPS.map((group) => ({
          key: group,
          label: GROUP_LABELS[group],
          children: SETTINGS.filter((meta) => meta.group === group).map((meta) => (
            <SettingField
              key={meta.key}
              meta={meta}
              setting={byKey.get(meta.key)}
              control={control}
              resetting={resettingKey === meta.key}
              onReset={resetToDefault}
            />
          )),
        }))}
      />
      <Button type="primary" htmlType="submit" loading={save.isPending}>
        Save changes
      </Button>
    </Form>
  );
}

function SettingsContent() {
  const { data, isPending, isError, error } = useSiteSettings();
  if (isError) {
    return (
      <Alert
        type="error"
        role="alert"
        showIcon
        title={error instanceof ApiError ? error.message : errorMessage(undefined)}
      />
    );
  }
  if (isPending) return <PageSpinner />;
  return <SettingsForm settings={data.settings} />;
}

/** ADM-05: `/admin/settings`, the site settings by group; a save sends only the changed keys. */
export function SettingsPage() {
  usePageTitle('Settings');
  return (
    <>
      <Typography.Title level={2}>Settings</Typography.Title>
      <Can
        perm="SITE_SETTINGS"
        fallback={<Alert type="warning" showIcon title="You may not change the site settings." />}
      >
        <SettingsContent />
      </Can>
    </>
  );
}
