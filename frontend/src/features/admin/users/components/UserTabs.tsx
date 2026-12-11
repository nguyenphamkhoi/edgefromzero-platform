import { Alert, Button, Empty, Space, Table, Tabs, Tag, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState } from 'react';
import { Can } from '../../../../shared/auth/Can';
import { useResendVerification, useResetTotp, useRevokeUserSessions, useUnban, useUnmute } from '../api';
import { formatTime } from '../format';
import type { OauthLinkInfo, SanctionEntry, SessionInfo, UserDetail } from '../types';
import { ConfirmButton } from './ConfirmButton';
import { RolesDialog } from './RolesDialog';
import { SanctionDialog } from './SanctionDialog';

const sessionColumns: ColumnsType<SessionInfo> = [
  { title: 'Device', dataIndex: 'device' },
  { title: 'IP', dataIndex: 'ip' },
  { title: 'Last used', dataIndex: 'lastUsedAt', render: (v: string | undefined) => formatTime(v) },
];

const linkColumns: ColumnsType<OauthLinkInfo> = [
  { title: 'Provider', dataIndex: 'provider' },
  { title: 'Linked', dataIndex: 'linkedAt', render: (v: string | undefined) => formatTime(v) },
];

const sanctionColumns: ColumnsType<SanctionEntry> = [
  { title: 'Kind', dataIndex: 'kind' },
  {
    title: 'State',
    dataIndex: 'active',
    render: (active: boolean | undefined) => (active ? <Tag color="red">Active</Tag> : <Tag>Past</Tag>),
  },
  { title: 'Reason', dataIndex: 'reason' },
  { title: 'Until', dataIndex: 'until', render: (v: string | undefined) => (v ? formatTime(v) : 'Permanent') },
  { title: 'Issued by', dataIndex: 'issuedBy' },
  { title: 'Issued', dataIndex: 'issuedAt', render: (v: string | undefined) => formatTime(v) },
  {
    title: 'Lifted',
    render: (_, row) => (row.liftedAt ? `${formatTime(row.liftedAt)} by ${row.liftedBy ?? ''}` : ''),
  },
];

function RolesTab({ user }: { user: UserDetail }) {
  const [open, setOpen] = useState(false);
  const roles = user.roles ?? [];
  return (
    <>
      <Space wrap style={{ marginBottom: 16 }}>
        {roles.map((role) => (
          <Tag key={role}>{role}</Tag>
        ))}
      </Space>
      <div>
        <Can perm="ROLE_ASSIGN">
          <Button onClick={() => setOpen(true)}>Change roles</Button>
          <RolesDialog userId={user.id ?? ''} roles={roles} open={open} onClose={() => setOpen(false)} />
        </Can>
      </div>
    </>
  );
}

function SessionsTab({ user }: { user: UserDetail }) {
  const revoke = useRevokeUserSessions(user.id ?? '');
  const sessions = user.sessions ?? [];
  return (
    <>
      <Table<SessionInfo>
        rowKey="id"
        columns={sessionColumns}
        dataSource={sessions}
        pagination={false}
        locale={{ emptyText: <Empty description="No live sessions" /> }}
        style={{ marginBottom: 16 }}
      />
      <ConfirmButton label="Revoke all sessions" title="Revoke all sessions?" danger mutation={revoke}>
        <Typography.Paragraph>
          Every session of this account ends. A device may keep working for up to 15 minutes until its short-lived
          access ends.
        </Typography.Paragraph>
      </ConfirmButton>
    </>
  );
}

function LoginsTab({ user }: { user: UserDetail }) {
  const resend = useResendVerification(user.id ?? '');
  const resetTotp = useResetTotp(user.id ?? '');
  const links = user.oauthLinks ?? [];
  return (
    <>
      <Typography.Title level={5}>Linked logins</Typography.Title>
      <Table<OauthLinkInfo>
        rowKey="provider"
        columns={linkColumns}
        dataSource={links}
        pagination={false}
        locale={{ emptyText: <Empty description="No linked logins" /> }}
        style={{ marginBottom: 24 }}
      />
      <Typography.Title level={5}>Email</Typography.Title>
      <Typography.Paragraph>
        {user.emailVerifiedAt ? `Verified on ${formatTime(user.emailVerifiedAt)}.` : 'Not verified yet.'}
      </Typography.Paragraph>
      <ConfirmButton
        label="Resend verification email"
        title="Resend the verification email?"
        disabled={!!user.emailVerifiedAt}
        mutation={resend}
      >
        <Typography.Paragraph>A new link is sent to {user.email}; the earlier links stop working.</Typography.Paragraph>
      </ConfirmButton>
      <Typography.Title level={5} style={{ marginTop: 24 }}>
        Two-factor authentication
      </Typography.Title>
      <Typography.Paragraph>{user.totpEnabled ? 'On.' : 'Off.'}</Typography.Paragraph>
      <ConfirmButton
        label="Reset two-factor authentication"
        title="Reset two-factor authentication?"
        danger
        disabled={!user.totpEnabled}
        mutation={resetTotp}
      >
        <Typography.Paragraph>
          The authenticator and the recovery codes are deleted and every session of this account ends. A staff account
          must set up two-factor authentication again at its next login.
        </Typography.Paragraph>
      </ConfirmButton>
    </>
  );
}

function SanctionsTab({ user }: { user: UserDetail }) {
  const [dialog, setDialog] = useState<'ban' | 'mute' | null>(null);
  const unban = useUnban(user.id ?? '');
  const unmute = useUnmute(user.id ?? '');
  return (
    <>
      <Space wrap style={{ marginBottom: 16 }}>
        <Can perm="USER_BAN">
          {user.banned ? (
            <ConfirmButton label="Unban" title="Unban this account?" mutation={unban}>
              <Typography.Paragraph>The account can log in again.</Typography.Paragraph>
            </ConfirmButton>
          ) : (
            <Button danger onClick={() => setDialog('ban')}>
              Ban
            </Button>
          )}
        </Can>
        <Can perm="USER_MUTE">
          {user.muted ? (
            <ConfirmButton label="Unmute" title="Unmute this account?" mutation={unmute}>
              <Typography.Paragraph>The account can post again.</Typography.Paragraph>
            </ConfirmButton>
          ) : (
            <Button onClick={() => setDialog('mute')}>Mute</Button>
          )}
        </Can>
      </Space>
      <Table<SanctionEntry>
        rowKey="id"
        columns={sanctionColumns}
        dataSource={user.sanctions ?? []}
        pagination={false}
        locale={{ emptyText: <Empty description="No sanctions" /> }}
      />
      <SanctionDialog userId={user.id ?? ''} kind="ban" open={dialog === 'ban'} onClose={() => setDialog(null)} />
      <SanctionDialog userId={user.id ?? ''} kind="mute" open={dialog === 'mute'} onClose={() => setDialog(null)} />
    </>
  );
}

export function UserTabs({ user }: { user: UserDetail }) {
  return (
    <>
      {user.banned && <Alert type="error" showIcon title="This account is banned." style={{ marginBottom: 16 }} />}
      <Tabs
        items={[
          { key: 'roles', label: 'Roles', children: <RolesTab user={user} /> },
          { key: 'sessions', label: 'Sessions', children: <SessionsTab user={user} /> },
          { key: 'logins', label: 'Logins and TOTP', children: <LoginsTab user={user} /> },
          { key: 'sanctions', label: 'Sanctions', children: <SanctionsTab user={user} /> },
        ]}
      />
    </>
  );
}
