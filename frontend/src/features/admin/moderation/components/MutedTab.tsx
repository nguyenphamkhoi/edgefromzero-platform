import { Alert, Button, Input, Space, Table, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useId, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { ConfirmActionDialog } from '../../users/components/ConfirmActionDialog';
import { useActiveMutes, useLiftMute } from '../api';
import { MUTE_QUERY_KEY, readMuteQuery, withParams } from '../filters';
import { MAX_SEARCH_LENGTH, MUTES_PAGE_SIZE, type ActiveMute } from '../types';

function formatTime(iso: string | null | undefined): string {
  return iso ? new Date(iso).toLocaleString() : '—';
}

function LiftMuteButton({ mute, onLifted }: { mute: ActiveMute; onLifted: () => void }) {
  const [open, setOpen] = useState(false);
  const lift = useLiftMute(mute.userId);
  const cancel = () => {
    lift.reset();
    setOpen(false);
  };
  const confirm = () => {
    // The row leaves the list once the list refetches, so the notice is set from the promise, not the observer.
    void lift.mutateAsync().then(
      () => {
        setOpen(false);
        onLifted();
      },
      () => undefined,
    );
  };
  return (
    <>
      <Button size="small" onClick={() => setOpen(true)} aria-label={`Lift mute of @${mute.handle}`}>
        Lift mute
      </Button>
      <ConfirmActionDialog
        title={`Lift the mute of @${mute.handle}?`}
        okText="Lift mute"
        open={open}
        pending={lift.isPending}
        error={lift.error}
        onConfirm={confirm}
        onCancel={cancel}
      >
        {mute.displayName} can post in the forum again at once.
      </ConfirmActionDialog>
    </>
  );
}

/**
 * ADM-04 (identity): the active Mutes, soonest end first, searched by handle or display name; "Lift mute" uses IDN-16's
 * endpoint and the row leaves the list. Shown only to holders of `SANCTION_VIEW`.
 */
export function MutedTab() {
  const id = useId();
  const [params, setParams] = useSearchParams();
  const q = readMuteQuery(params);
  const [paging, setPaging] = useState({ q, page: 0 });
  const page = paging.q === q ? paging.page : 0;
  const [notice, setNotice] = useState<string | null>(null);
  const { data, isFetching, error } = useActiveMutes({ q, page, size: MUTES_PAGE_SIZE });

  const columns: ColumnsType<ActiveMute> = [
    {
      title: 'Member',
      render: (_, mute) => (
        <Space orientation="vertical" size={0}>
          <Link to={`/admin/users/${mute.userId}`}>@{mute.handle}</Link>
          <Typography.Text type="secondary">{mute.displayName}</Typography.Text>
        </Space>
      ),
    },
    { title: 'Reason', dataIndex: 'reason' },
    { title: 'Until', dataIndex: 'until', render: (value: string | null | undefined) => formatTime(value) },
    { title: 'Issued by', dataIndex: 'issuedBy' },
    { title: 'Issued', dataIndex: 'issuedAt', render: (value: string) => formatTime(value) },
    {
      title: 'Actions',
      render: (_, mute) => (
        <Can perm="USER_MUTE">
          <LiftMuteButton mute={mute} onLifted={() => setNotice(`Mute of @${mute.handle} lifted.`)} />
        </Can>
      ),
    },
  ];

  return (
    <>
      {notice && (
        <Alert
          type="success"
          role="status"
          showIcon
          closable
          title={notice}
          onClose={() => setNotice(null)}
          style={{ marginBottom: 16 }}
        />
      )}
      <Space wrap align="end" style={{ marginBottom: 16 }} role="group" aria-label="Muted member filters">
        <Space orientation="vertical" size={4}>
          <label htmlFor={`${id}-q`}>Search muted members</label>
          <Input.Search
            key={q ?? ''}
            id={`${id}-q`}
            aria-label="Search muted members"
            allowClear
            maxLength={MAX_SEARCH_LENGTH}
            defaultValue={q}
            style={{ width: 260 }}
            onSearch={(value) => setParams(withParams(params, { [MUTE_QUERY_KEY]: value.trim() }))}
          />
        </Space>
      </Space>
      {error && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={error instanceof ApiError ? error.message : errorMessage(undefined)}
          style={{ marginBottom: 16 }}
        />
      )}
      <Table<ActiveMute>
        caption="Muted members"
        rowKey="userId"
        columns={columns}
        dataSource={data?.items ?? []}
        loading={isFetching}
        locale={{ emptyText: 'No member is muted.' }}
        pagination={{
          current: page + 1,
          pageSize: MUTES_PAGE_SIZE,
          total: data?.total ?? 0,
          showSizeChanger: false,
          onChange: (next) => setPaging({ q, page: next - 1 }),
        }}
      />
    </>
  );
}
