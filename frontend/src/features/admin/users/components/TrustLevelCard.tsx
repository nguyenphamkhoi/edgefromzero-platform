import { Alert, Button, Card, Form, Select, Space, Switch, Typography } from 'antd';
import { useEffect, useId, useState } from 'react';
import { Controller, useForm, useWatch } from 'react-hook-form';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { useSetTrustLevel } from '../api';
import { trustLevelSchema, type TrustLevelValues } from '../schemas';
import { TRUST_LEVELS, type UserDetail } from '../types';
import { ConfirmActionDialog } from './ConfirmActionDialog';

function lockText(locked: boolean): string {
  return locked ? 'Locked: the nightly job leaves this level alone.' : 'Not locked: the nightly job recomputes it.';
}

/** Without USER_MANAGE: the level and the lock, read only. */
function TrustLevelReadOnly({ user }: { user: UserDetail }) {
  return (
    <>
      <Typography.Paragraph style={{ marginBottom: 4 }}>Trust level {user.trustLevel}</Typography.Paragraph>
      <Typography.Paragraph type="secondary">{lockText(user.trustLevelLocked)}</Typography.Paragraph>
    </>
  );
}

function errorText(error: unknown): string {
  return error instanceof ApiError ? error.message : errorMessage(undefined);
}

/** IDN-15: the manual override of the trust level; level 3 is never given by the job and is always locked. */
function TrustLevelForm({ user }: { user: UserDetail }) {
  const id = useId();
  const setTrustLevel = useSetTrustLevel(user.id);
  const [confirming, setConfirming] = useState(false);
  const current: TrustLevelValues = { level: user.trustLevel, locked: user.trustLevelLocked };
  const { control, handleSubmit, reset, setValue } = useForm<TrustLevelValues>({
    resolver: zodResolver(trustLevelSchema),
    defaultValues: current,
  });
  const [level, locked] = useWatch({ control, name: ['level', 'locked'] });

  // A saved change (or another tab's) arrives through the detail query: the form follows it.
  useEffect(() => {
    reset({ level: user.trustLevel, locked: user.trustLevelLocked });
  }, [reset, user.trustLevel, user.trustLevelLocked]);

  const unchanged = level === current.level && locked === current.locked;

  function save(values: TrustLevelValues) {
    setTrustLevel.mutate(values, { onSuccess: () => setConfirming(false) });
  }

  function submit(values: TrustLevelValues) {
    setTrustLevel.reset();
    if (values.level === 3) setConfirming(true);
    else save(values);
  }

  function cancelConfirm() {
    setTrustLevel.reset();
    setConfirming(false);
  }

  return (
    <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(submit)(e)}>
      {setTrustLevel.error !== null && !confirming && (
        <Alert type="error" role="alert" showIcon title={errorText(setTrustLevel.error)} style={{ marginBottom: 16 }} />
      )}
      <Space wrap align="start" size="large">
        <Controller
          name="level"
          control={control}
          render={({ field }) => (
            <Form.Item label="Level" htmlFor={`${id}-level`} style={{ minWidth: 160 }}>
              <Select<number>
                id={`${id}-level`}
                aria-label="Level"
                value={field.value}
                options={TRUST_LEVELS.map((value) => ({ value, label: `Trust level ${value}` }))}
                onChange={(next) => {
                  field.onChange(next);
                  if (next === 3) setValue('locked', true);
                }}
              />
            </Form.Item>
          )}
        />
        <Controller
          name="locked"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Locked"
              htmlFor={`${id}-locked`}
              extra={level === 3 ? 'Trust level 3 is always locked.' : 'The nightly job leaves a locked level alone.'}
            >
              <Switch
                id={`${id}-locked`}
                aria-label="Locked"
                checked={field.value}
                disabled={level === 3}
                onChange={(checked) => field.onChange(checked)}
              />
            </Form.Item>
          )}
        />
      </Space>
      <div>
        <Button type="primary" htmlType="submit" disabled={unchanged} loading={setTrustLevel.isPending && !confirming}>
          Save trust level
        </Button>
      </div>
      <ConfirmActionDialog
        title="Set trust level 3?"
        okText="Set trust level 3"
        open={confirming}
        pending={setTrustLevel.isPending}
        error={setTrustLevel.error}
        onConfirm={() => save({ level: 3, locked: true })}
        onCancel={cancelConfirm}
      >
        <Typography.Paragraph>
          Trust level 3 is given by hand only and is always locked: the nightly job never changes it. You can lower it
          here later.
        </Typography.Paragraph>
      </ConfirmActionDialog>
    </Form>
  );
}

export function TrustLevelCard({ user }: { user: UserDetail }) {
  return (
    <Card title="Trust level" size="small" style={{ marginBottom: 16, maxWidth: 560 }}>
      <Can perm="USER_MANAGE" fallback={<TrustLevelReadOnly user={user} />}>
        <TrustLevelForm user={user} />
      </Can>
    </Card>
  );
}
