import { Alert, Button, Table, Tag, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { formatInZone } from '../../../../shared/time/zonedTime';
import { ConfirmDialog } from '../../components/ConfirmDialog';
import { useTimeZone } from '../../trades/api';
import { useMyShares, useUnshareTrade } from '../api';
import { threadPath, type TradeShare } from '../types';

const PAGE_SIZE = 20;

function problem(error: unknown): string {
  return error instanceof ApiError ? error.message : errorMessage(undefined);
}

/**
 * JRN-15: `/journal/shares`, the member's Shared trades, newest first, with the forum Thread's link and "Unshare", which
 * hides the Thread and its screenshots after a confirmation.
 */
export function SharesPage() {
  usePageTitle('Shared trades');
  const { timeZone } = useTimeZone();
  const [page, setPage] = useState(0);
  const { data, isFetching, isError, error } = useMyShares(page, PAGE_SIZE);
  const unshare = useUnshareTrade();
  const [unsharing, setUnsharing] = useState<TradeShare | null>(null);

  function closeUnshare() {
    unshare.reset();
    setUnsharing(null);
  }

  const columns: ColumnsType<TradeShare> = [
    { title: 'Shared', dataIndex: 'sharedAt', render: (value: string) => formatInZone(value, timeZone) },
    {
      title: 'Title',
      dataIndex: 'title',
      render: (title: string, row) =>
        row.tradeId ? <Link to={`/journal/trades/${row.tradeId}`}>{title}</Link> : title,
    },
    {
      title: 'Status',
      dataIndex: 'status',
      render: (status: TradeShare['status'], row) =>
        status === 'SHARED' ? (
          <Tag color="green">Shared</Tag>
        ) : (
          <Tag>{row.unsharedAt ? `Unshared ${formatInZone(row.unsharedAt, timeZone)}` : 'Unshared'}</Tag>
        ),
    },
    {
      title: 'Thread',
      key: 'thread',
      render: (_: unknown, row) =>
        row.thread ? (
          <Link to={threadPath(row.thread)}>Open the thread</Link>
        ) : (
          <Typography.Text type="secondary">{row.status === 'SHARED' ? 'Not ready yet' : 'Hidden'}</Typography.Text>
        ),
    },
    {
      title: 'Actions',
      key: 'actions',
      render: (_: unknown, row) =>
        row.status === 'SHARED' ? (
          <Button size="small" danger aria-label={`Unshare ${row.title}`} onClick={() => setUnsharing(row)}>
            Unshare
          </Button>
        ) : null,
    },
  ];

  return (
    <>
      <Typography.Title level={2}>Shared trades</Typography.Title>
      <Typography.Paragraph>
        Trades you posted to the forum&apos;s Trade reviews. Share a closed trade from its page. Unsharing hides the
        thread and its screenshots; the posted copy never changes when you edit the trade.
      </Typography.Paragraph>
      {isError && <Alert type="error" role="alert" showIcon title={problem(error)} style={{ marginBottom: 16 }} />}
      <Table<TradeShare>
        rowKey="id"
        columns={columns}
        dataSource={data?.items ?? []}
        loading={isFetching}
        locale={{ emptyText: 'No shared trades yet.' }}
        pagination={{
          current: page + 1,
          pageSize: PAGE_SIZE,
          total: data?.total ?? 0,
          showSizeChanger: false,
          hideOnSinglePage: true,
          onChange: (next) => setPage(next - 1),
        }}
      />
      <ConfirmDialog
        title="Unshare trade"
        okText="Unshare"
        open={unsharing !== null}
        pending={unshare.isPending}
        error={unshare.error}
        onConfirm={() => unsharing && unshare.mutate(unsharing.id, { onSuccess: closeUnshare })}
        onCancel={closeUnshare}
      >
        <Typography.Paragraph>
          {unsharing &&
            `Unshare “${unsharing.title}”? Its forum thread is hidden with its replies, and its screenshots are deleted from the forum.`}
        </Typography.Paragraph>
      </ConfirmDialog>
    </>
  );
}
