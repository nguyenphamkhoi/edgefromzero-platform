import { Alert, Button, Form, Input, Select, Space, Table, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState } from 'react';
import { ConfirmButton } from '../../users/components/ConfirmButton';
import { useDeliveries, useDeliveryAction } from '../api';
import { formatTime } from '../format';
import type { Delivery, DeliveryListStatus, DeliveryQuery } from '../types';

const PAGE_SIZE = 25;

interface FilterValues {
  status: DeliveryListStatus;
  template?: string;
}

function DeliveryActions({ delivery }: { delivery: Delivery }) {
  const retry = useDeliveryAction(delivery, 'retry');
  const discard = useDeliveryAction(delivery, 'discard');
  if (delivery.status !== 'FAILED') return null;
  return (
    <Space>
      <ConfirmButton label="Retry" title="Retry this email?" mutation={retry}>
        <Typography.Paragraph>
          The email to {delivery.toAddress} goes back into the queue with no attempts; the sender sends it within the
          daily cap.
        </Typography.Paragraph>
      </ConfirmButton>
      <ConfirmButton label="Discard" title="Discard this email?" danger mutation={discard}>
        <Typography.Paragraph>The email to {delivery.toAddress} will not be sent.</Typography.Paragraph>
      </ConfirmButton>
    </Space>
  );
}

const columns: ColumnsType<Delivery> = [
  { title: 'Created', dataIndex: 'createdAt', render: (v: string) => formatTime(v) },
  { title: 'To', dataIndex: 'toAddress' },
  { title: 'Template', dataIndex: 'templateCode' },
  { title: 'Priority', dataIndex: 'priority' },
  { title: 'Status', dataIndex: 'status' },
  { title: 'Attempts', dataIndex: 'attempts' },
  // Plain text: the error is never rendered as HTML.
  { title: 'Last error', dataIndex: 'lastError' },
  { title: 'Next attempt', dataIndex: 'nextAttemptAt', render: (v: string) => formatTime(v) },
  { title: 'Actions', key: 'actions', render: (_, row) => <DeliveryActions delivery={row} /> },
];

/** The "Failed emails" tab: filter by status and template, retry or discard a failed email. */
export function FailedEmailsTab() {
  const [filters, setFilters] = useState<DeliveryQuery>({ status: 'FAILED' });
  const [page, setPage] = useState(0);
  const { data, isFetching, isError } = useDeliveries({ ...filters, page, size: PAGE_SIZE });

  return (
    <>
      <Form<FilterValues>
        layout="inline"
        noValidate
        initialValues={{ status: 'FAILED' }}
        style={{ marginBottom: 16, rowGap: 8 }}
        onFinish={(values) => {
          setFilters({ status: values.status, template: values.template?.trim() || undefined });
          setPage(0);
        }}
      >
        <Form.Item name="status" label="Status">
          <Select<DeliveryListStatus>
            style={{ width: 140 }}
            options={[
              { value: 'FAILED', label: 'Failed' },
              { value: 'PENDING', label: 'Pending' },
              { value: 'DISCARDED', label: 'Discarded' },
            ]}
          />
        </Form.Item>
        <Form.Item name="template" label="Template">
          <Input allowClear />
        </Form.Item>
        <Form.Item>
          <Button type="primary" htmlType="submit">
            Filter
          </Button>
        </Form.Item>
      </Form>
      {isError && <Alert type="error" showIcon title="The emails could not be loaded." style={{ marginBottom: 16 }} />}
      <Table<Delivery>
        rowKey="id"
        columns={columns}
        dataSource={data?.items ?? []}
        loading={isFetching}
        scroll={{ x: true }}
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
