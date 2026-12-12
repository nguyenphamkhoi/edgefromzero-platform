import { Alert, Button, Drawer, Form, Select, Space, Spin, Table, Tag, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState } from 'react';
import { ConfirmButton } from '../../users/components/ConfirmButton';
import { useDeadLetter, useDeadLetterAction, useDeadLetters } from '../api';
import { formatTime } from '../format';
import {
  DEAD_LETTER_MODULES,
  type DeadLetter,
  type DeadLetterModule,
  type DeadLetterQuery,
  type DeadLetterStatus,
} from '../types';

const PAGE_SIZE = 25;
const NOT_REDRIVABLE = 'Sensitive event: no envelope is kept, so it cannot be re-driven. It can be discarded.';

interface FilterValues {
  module: DeadLetterModule | 'all';
  status: DeadLetterStatus;
}

interface Target {
  module: string;
  id: string;
}

function DeadLetterActions({ deadLetter, onOpen }: { deadLetter: DeadLetter; onOpen: (target: Target) => void }) {
  const redrive = useDeadLetterAction(deadLetter, 'redrive');
  const discard = useDeadLetterAction(deadLetter, 'discard');
  const what = `${deadLetter.eventType} for ${deadLetter.subscriber} (${deadLetter.module})`;
  return (
    <Space wrap>
      <Button onClick={() => onOpen({ module: deadLetter.module, id: deadLetter.id })}>Details</Button>
      {deadLetter.status === 'DEAD' && !deadLetter.sensitive && (
        <ConfirmButton label="Re-drive" title="Re-drive this dead letter?" mutation={redrive}>
          <Typography.Paragraph>
            The event {what} is delivered again to that subscriber in the next relay round.
          </Typography.Paragraph>
        </ConfirmButton>
      )}
      {deadLetter.status !== 'REDRIVE' && (
        <ConfirmButton label="Discard" title="Discard this dead letter?" danger mutation={discard}>
          <Typography.Paragraph>
            The dead letter of {what} is deleted; it cannot be re-driven later.
          </Typography.Paragraph>
        </ConfirmButton>
      )}
      {deadLetter.sensitive && <Tag>Cannot be re-driven</Tag>}
    </Space>
  );
}

function DeadLetterDrawer({ target, onClose }: { target: Target | null; onClose: () => void }) {
  const { data, isPending, isError } = useDeadLetter(target);
  return (
    <Drawer title="Dead letter" open={target !== null} onClose={onClose} size="large" destroyOnHidden>
      {isError && <Alert type="error" showIcon title="The dead letter could not be loaded." />}
      {target !== null && isPending && <Spin />}
      {data && (
        <>
          <Typography.Paragraph>
            {data.eventType} · {data.subscriber} · {data.module} · {data.status} · {formatTime(data.createdAt)}
          </Typography.Paragraph>
          <Typography.Text strong>Error</Typography.Text>
          {/* Plain text only: the error and the envelope are never rendered as HTML. */}
          <pre data-testid="dead-letter-error" style={{ whiteSpace: 'pre-wrap' }}>
            {data.error}
          </pre>
          <Typography.Text strong>Envelope</Typography.Text>
          {data.envelope ? (
            <pre data-testid="dead-letter-envelope">{JSON.stringify(data.envelope, null, 2)}</pre>
          ) : (
            <Alert type="info" showIcon title={NOT_REDRIVABLE} />
          )}
        </>
      )}
    </Drawer>
  );
}

/** The "Dead letters" tab: filter by module and status, read the error and the envelope, re-drive or discard. */
export function DeadLettersTab() {
  const [filters, setFilters] = useState<DeadLetterQuery>({ status: 'DEAD' });
  const [page, setPage] = useState(0);
  const [target, setTarget] = useState<Target | null>(null);
  const { data, isFetching, isError } = useDeadLetters({ ...filters, page, size: PAGE_SIZE });

  const columns: ColumnsType<DeadLetter> = [
    { title: 'Created', dataIndex: 'createdAt', render: (v: string) => formatTime(v) },
    { title: 'Module', dataIndex: 'module' },
    { title: 'Event type', dataIndex: 'eventType' },
    { title: 'Subscriber', dataIndex: 'subscriber' },
    { title: 'Status', dataIndex: 'status' },
    { title: 'Actions', key: 'actions', render: (_, row) => <DeadLetterActions deadLetter={row} onOpen={setTarget} /> },
  ];

  return (
    <>
      <Form<FilterValues>
        layout="inline"
        noValidate
        initialValues={{ module: 'all', status: 'DEAD' }}
        style={{ marginBottom: 16, rowGap: 8 }}
        onFinish={(values) => {
          setFilters({ status: values.status, module: values.module === 'all' ? undefined : values.module });
          setPage(0);
        }}
      >
        <Form.Item name="module" label="Module">
          <Select
            style={{ width: 160 }}
            options={[
              { value: 'all', label: 'All modules' },
              ...DEAD_LETTER_MODULES.map((m) => ({ value: m, label: m })),
            ]}
          />
        </Form.Item>
        <Form.Item name="status" label="Status">
          <Select<DeadLetterStatus>
            style={{ width: 140 }}
            options={[
              { value: 'DEAD', label: 'Dead' },
              { value: 'REDRIVE', label: 'Re-drive' },
              { value: 'REDRIVEN', label: 'Re-driven' },
            ]}
          />
        </Form.Item>
        <Form.Item>
          <Button type="primary" htmlType="submit">
            Filter
          </Button>
        </Form.Item>
      </Form>
      {isError && (
        <Alert type="error" showIcon title="The dead letters could not be loaded." style={{ marginBottom: 16 }} />
      )}
      <Table<DeadLetter>
        rowKey="id"
        columns={columns}
        dataSource={data?.items ?? []}
        loading={isFetching}
        scroll={{ x: true }}
        expandable={{
          expandedRowRender: (row) => (
            <pre data-testid="dead-letter-row-error" style={{ whiteSpace: 'pre-wrap' }}>
              {row.error}
            </pre>
          ),
        }}
        pagination={{
          current: page + 1,
          pageSize: PAGE_SIZE,
          total: data?.total ?? 0,
          showSizeChanger: false,
          onChange: (next) => setPage(next - 1),
        }}
      />
      <DeadLetterDrawer target={target} onClose={() => setTarget(null)} />
    </>
  );
}
