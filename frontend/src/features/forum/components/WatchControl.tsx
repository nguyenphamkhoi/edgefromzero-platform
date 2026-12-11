import { Button, Select, Space, Typography } from 'antd';
import { useId } from 'react';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { hasPerm, useAuthStore } from '../../../shared/auth/authStore';
import { useMySubscription, useSetMySubscription, type WatchTarget } from '../api';
import type { WatchLevel } from '../types';

const LEVELS: { value: WatchLevel; label: string }[] = [
  { value: 'WATCHING', label: 'Watching' },
  { value: 'NORMAL', label: 'Normal' },
  { value: 'MUTED', label: 'Muted' },
];

const HELP: Record<WatchLevel, string> = {
  WATCHING: 'You hear about every reply.',
  NORMAL: 'You hear only when someone mentions you.',
  MUTED: 'You hear nothing about it.',
};

/**
 * FRM-10: the signed-in member's Watch level of a thread or a category, saved on change (optimistic, back to the
 * previous level on an error). A level that comes from the category or the default says so, and one set here can be
 * reset to it. Shown only to members who may take part in the forum.
 */
export function WatchControl(target: WatchTarget) {
  const allowed = useAuthStore((s) => hasPerm(s.user, 'FORUM_PARTICIPATE'));
  const id = useId();
  const { data } = useMySubscription(target, allowed);
  const save = useSetMySubscription(target);
  if (!allowed) return null;

  const isThread = 'thread' in target;
  const inheritedText = isThread ? 'Inherits from the category.' : 'The default level.';
  const failure = save.error instanceof ApiError ? save.error : undefined;

  return (
    <div style={{ marginTop: 8 }}>
      <Space size="small" wrap align="center">
        <label htmlFor={id}>Notifications</label>
        <Select<WatchLevel>
          id={id}
          aria-label={isThread ? 'Notifications for this thread' : 'Notifications for this category'}
          value={data?.level}
          loading={data === undefined}
          style={{ minWidth: 140 }}
          onChange={(level) => save.mutate(level)}
          options={LEVELS}
        />
        {data && (
          <Typography.Text type="secondary">
            {HELP[data.level]} {data.inherited && inheritedText}
          </Typography.Text>
        )}
        {data && !data.inherited && (
          <Button type="link" size="small" disabled={save.isPending} onClick={() => save.mutate(null)}>
            {isThread ? 'Use the category level' : 'Use the default'}
          </Button>
        )}
      </Space>
      {save.isError && (
        <Typography.Paragraph type="danger" role="alert" style={{ marginTop: 4, marginBottom: 0 }}>
          {errorMessage(failure?.code)}
        </Typography.Paragraph>
      )}
    </div>
  );
}
