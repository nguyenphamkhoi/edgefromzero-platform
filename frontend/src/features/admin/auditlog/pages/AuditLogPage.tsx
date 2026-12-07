import { Alert, Button, DatePicker, Form, Input, Table, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import type { Dayjs } from 'dayjs';
import { useState } from 'react';
import { Can } from '../../../../shared/auth/Can';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { useAuditLog } from '../api';
import type { AuditLogItem, AuditLogQuery } from '../types';

interface FilterValues {
  actorId?: string;
  action?: string;
  targetType?: string;
  targetId?: string;
  range?: [Dayjs | null, Dayjs | null] | null;
}

const PAGE_SIZE = 50;

function clean(value: string | undefined): string | undefined {
  const trimmed = value?.trim();
  return trimmed ? trimmed : undefined;
}

function toQuery(values: FilterValues): AuditLogQuery {
  return {
    actorId: clean(values.actorId),
    action: clean(values.action),
    targetType: clean(values.targetType),
    targetId: clean(values.targetId),
    from: values.range?.[0]?.toISOString(),
    to: values.range?.[1]?.toISOString(),
  };
}

/** The viewer's own time zone. */
function formatTime(iso: string | undefined): string {
  return iso ? new Date(iso).toLocaleString() : '';
}

function json(value: unknown): string {
  return value == null ? '(none)' : JSON.stringify(value, null, 2);
}

const columns: ColumnsType<AuditLogItem> = [
  { title: 'Time', dataIndex: 'occurredAt', render: (v: string | undefined) => formatTime(v) },
  { title: 'Actor', dataIndex: 'actorLabel' },
  { title: 'Action', dataIndex: 'action' },
  { title: 'Target', render: (_, row) => `${row.targetType ?? ''} ${row.targetId ?? ''}`.trim() },
  { title: 'IP', dataIndex: 'ip' },
];

function Details({ item }: { item: AuditLogItem }) {
  // Plain text only: the values are never rendered as HTML.
  return (
    <div>
      <Typography.Text strong>Before</Typography.Text>
      <pre data-testid="audit-before">{json(item.before)}</pre>
      <Typography.Text strong>After</Typography.Text>
      <pre data-testid="audit-after">{json(item.after)}</pre>
    </div>
  );
}

function AuditLogContent() {
  const [filters, setFilters] = useState<AuditLogQuery>({});
  const [page, setPage] = useState(0);
  const { data, isFetching, isError } = useAuditLog({ ...filters, page, size: PAGE_SIZE });

  return (
    <>
      <Form<FilterValues>
        layout="inline"
        noValidate
        style={{ marginBottom: 16, rowGap: 8 }}
        onFinish={(values) => {
          setFilters(toQuery(values));
          setPage(0);
        }}
      >
        <Form.Item name="actorId" label="Actor id">
          <Input allowClear />
        </Form.Item>
        <Form.Item name="action" label="Action">
          <Input allowClear />
        </Form.Item>
        <Form.Item name="targetType" label="Target type">
          <Input allowClear />
        </Form.Item>
        <Form.Item name="targetId" label="Target id">
          <Input allowClear />
        </Form.Item>
        <Form.Item name="range" label="Period">
          <DatePicker.RangePicker showTime />
        </Form.Item>
        <Form.Item>
          <Button type="primary" htmlType="submit">
            Filter
          </Button>
        </Form.Item>
      </Form>
      {isError && (
        <Alert type="error" showIcon message="The audit log could not be loaded." style={{ marginBottom: 16 }} />
      )}
      <Table<AuditLogItem>
        rowKey="id"
        columns={columns}
        dataSource={data?.items ?? []}
        loading={isFetching}
        expandable={{ expandedRowRender: (item) => <Details item={item} /> }}
        pagination={{
          current: page + 1,
          pageSize: PAGE_SIZE,
          total: data?.total ?? 0,
          showSizeChanger: false,
          onChange: (next) => setPage(next - 1),
        }}
      />
    </>
  );
}

export function AuditLogPage() {
  usePageTitle('Audit log');
  return (
    <>
      <Typography.Title level={2}>Audit log</Typography.Title>
      <Can perm="AUDIT_READ" fallback={<Alert type="warning" showIcon message="You may not read the audit log." />}>
        <AuditLogContent />
      </Can>
    </>
  );
}
