import { Alert, Button, Space, Table, Tag, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState } from 'react';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { ConfirmDialog } from '../../components/ConfirmDialog';
import { useDeleteInstrument, useInstruments } from '../api';
import { InstrumentDialog } from '../components/InstrumentDialog';
import type { Instrument } from '../types';

const PAGE_SIZE = 50;

/** The open dialog: none, a new Instrument, or the Instrument being edited. */
type Editing = { instrument: Instrument | null } | null;

/**
 * JRN-01: `/journal/instruments`, the member's Instruments (started from the default list) with add, edit and delete.
 * The note asks the member to match the values to their broker's contract specification.
 */
export function InstrumentsPage() {
  usePageTitle('Instruments');
  const [page, setPage] = useState(0);
  const { data, isFetching, isError, error } = useInstruments(page, PAGE_SIZE);
  const remove = useDeleteInstrument();
  const [editing, setEditing] = useState<Editing>(null);
  const [deleting, setDeleting] = useState<Instrument | null>(null);

  function closeDelete() {
    remove.reset();
    setDeleting(null);
  }

  const columns: ColumnsType<Instrument> = [
    { title: 'Symbol', dataIndex: 'symbol', render: (symbol: string) => <Tag>{symbol}</Tag> },
    { title: 'Contract size', dataIndex: 'contractSize' },
    { title: 'Tick size', dataIndex: 'tickSize' },
    { title: 'Tick value', dataIndex: 'tickValue' },
    { title: 'Digits', dataIndex: 'digits' },
    { title: 'Quote currency', dataIndex: 'quoteCurrency' },
    {
      title: 'Actions',
      key: 'actions',
      render: (_: unknown, row) => (
        <Space>
          <Button size="small" aria-label={`Edit ${row.symbol}`} onClick={() => setEditing({ instrument: row })}>
            Edit
          </Button>
          <Button size="small" danger aria-label={`Delete ${row.symbol}`} onClick={() => setDeleting(row)}>
            Delete
          </Button>
        </Space>
      ),
    },
  ];

  return (
    <>
      <Typography.Title level={2}>Instruments</Typography.Title>
      <Alert
        type="info"
        showIcon
        title="Match these values to your broker's contract specification."
        description="Your list starts with common instruments set for a USD account. Contract size, tick size, tick value and digits differ between brokers, and the tick value is in your account currency; results are computed from them."
        style={{ marginBottom: 16 }}
      />
      <Button type="primary" style={{ marginBottom: 16 }} onClick={() => setEditing({ instrument: null })}>
        New instrument
      </Button>
      {isError && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={error instanceof ApiError ? error.message : errorMessage(undefined)}
          style={{ marginBottom: 16 }}
        />
      )}
      <Table<Instrument>
        rowKey="id"
        columns={columns}
        dataSource={data?.items ?? []}
        loading={isFetching}
        locale={{ emptyText: 'No instruments yet.' }}
        pagination={{
          current: page + 1,
          pageSize: PAGE_SIZE,
          total: data?.total ?? 0,
          showSizeChanger: false,
          hideOnSinglePage: true,
          onChange: (next) => setPage(next - 1),
        }}
      />
      {editing && (
        <InstrumentDialog
          key={editing.instrument?.id ?? 'new'}
          instrument={editing.instrument}
          onClose={() => setEditing(null)}
        />
      )}
      <ConfirmDialog
        title="Delete instrument"
        okText="Delete"
        open={deleting !== null}
        pending={remove.isPending}
        error={remove.error}
        onConfirm={() => deleting && remove.mutate(deleting.id, { onSuccess: closeDelete })}
        onCancel={closeDelete}
      >
        <Typography.Paragraph>
          Delete the instrument “{deleting?.symbol}”? An instrument with trades cannot be deleted.
        </Typography.Paragraph>
      </ConfirmDialog>
    </>
  );
}
