import { Alert, Button, Space, Table, Tag, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { RuleFlagBadges } from '../../rules/components/RuleFlagBadges';
import { formatInZone } from '../../../../shared/time/zonedTime';
import { useTimeZone, useTrades } from '../api';
import { ExportTradesButton } from '../components/ExportTradesButton';
import { SignedValue } from '../components/SignedValue';
import { TradeFilters, type TradeFilterValues } from '../components/TradeFilters';
import { endOfDay, startOfDay } from '../schemas';
import { DIRECTION_LABELS, STATUS_LABELS, type TradeFilter, type TradeListItem } from '../types';

const PAGE_SIZE = 50;

function toFilter(values: TradeFilterValues, timeZone: string): TradeFilter {
  const { fromDate, toDate, ...rest } = values;
  const filter: TradeFilter = Object.fromEntries(Object.entries(rest).filter(([, value]) => value !== undefined));
  if (fromDate) filter.from = startOfDay(fromDate, timeZone);
  if (toDate) filter.to = endOfDay(toDate, timeZone);
  return filter;
}

/**
 * JRN-02: `/journal/trades`, the member's Trades, newest entry first, under the Trade filter. The net result and the
 * R-multiple are green when positive and red when negative; a planned Trade sorts by when it was written down.
 */
export function TradesPage() {
  usePageTitle('Trades');
  const { timeZone } = useTimeZone();
  const [values, setValues] = useState<TradeFilterValues>({});
  const [page, setPage] = useState(0);
  const [searchParams, setSearchParams] = useSearchParams();
  const toReview = searchParams.get('toReview') === 'true';
  const filter = toFilter(values, timeZone);
  if (toReview) filter.toReview = true;
  const { data, isFetching, isError, error } = useTrades(filter, page, PAGE_SIZE);

  const columns: ColumnsType<TradeListItem> = [
    {
      title: 'Entered',
      key: 'entered',
      render: (_: unknown, row) => formatInZone(row.openedAt ?? row.createdAt, timeZone),
    },
    {
      title: 'Instrument',
      dataIndex: 'symbol',
      render: (symbol: string, row) => <Link to={`/journal/trades/${row.id}`}>{symbol}</Link>,
    },
    {
      title: 'Direction',
      dataIndex: 'direction',
      render: (value: TradeListItem['direction']) => DIRECTION_LABELS[value],
    },
    {
      title: 'Status',
      dataIndex: 'status',
      render: (value: TradeListItem['status'], row) => (
        <Space size={4} wrap>
          <Tag>{STATUS_LABELS[value]}</Tag>
          {row.toReview && <Tag color="gold">To review</Tag>}
        </Space>
      ),
    },
    { title: 'Account', dataIndex: 'accountName' },
    { title: 'Setup', dataIndex: 'setupName', render: (name: string | null | undefined) => name ?? '—' },
    { title: 'Size', dataIndex: 'size', render: (size: string | null | undefined) => size ?? '—' },
    {
      title: 'Net result',
      dataIndex: 'netResult',
      render: (net: string | null | undefined, row) => <SignedValue value={net} suffix={row.currency} />,
    },
    {
      title: 'R',
      dataIndex: 'rMultiple',
      render: (r: string | null | undefined) => <SignedValue value={r} suffix="R" />,
    },
    {
      title: 'Rule alerts',
      dataIndex: 'ruleFlags',
      render: (flags: string[]) => <RuleFlagBadges flags={flags} />,
    },
    {
      title: 'Tags',
      dataIndex: 'tags',
      render: (tags: string[]) => (
        <Space size={4} wrap>
          {tags.map((tag) => (
            <Tag key={tag}>{tag}</Tag>
          ))}
        </Space>
      ),
    },
  ];

  return (
    <>
      <Typography.Title level={2}>Trades</Typography.Title>
      <Space style={{ marginBottom: 16 }}>
        <Link to="/journal/trades/new">
          <Button type="primary">New trade</Button>
        </Link>
        <ExportTradesButton filter={filter} />
      </Space>
      {toReview && (
        <Alert
          type="info"
          showIcon
          title="Closed trades waiting for a review, oldest close first."
          action={
            <Button
              size="small"
              onClick={() => {
                setSearchParams({}, { replace: true });
                setPage(0);
              }}
            >
              Show all trades
            </Button>
          }
          style={{ marginBottom: 16 }}
        />
      )}
      <TradeFilters
        value={values}
        onChange={(next) => {
          setValues(next);
          setPage(0);
        }}
      />
      {isError && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={error instanceof ApiError ? error.message : errorMessage(undefined)}
          style={{ marginBottom: 16 }}
        />
      )}
      <Table<TradeListItem>
        rowKey="id"
        columns={columns}
        dataSource={data?.items ?? []}
        loading={isFetching}
        scroll={{ x: true }}
        locale={{ emptyText: 'No trades here. Record your first trade.' }}
        pagination={{
          current: page + 1,
          pageSize: PAGE_SIZE,
          total: data?.total ?? 0,
          showSizeChanger: false,
          hideOnSinglePage: true,
          onChange: (next) => setPage(next - 1),
        }}
      />
    </>
  );
}
