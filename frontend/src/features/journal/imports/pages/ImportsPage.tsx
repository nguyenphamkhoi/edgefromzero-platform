import { Alert, Button, Spin, Table, Tag, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState } from 'react';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { formatInZone } from '../../../../shared/time/zonedTime';
import { ConfirmDialog } from '../../components/ConfirmDialog';
import { useTimeZone } from '../../trades/api';
import { useImport, useImports, useUndoImport } from '../api';
import { FORMAT_LABELS, type ImportBatch } from '../types';

const PAGE_SIZE = 20;

function problem(error: unknown): string {
  return error instanceof ApiError ? error.message : errorMessage(undefined);
}

function plural(count: number, word: string): string {
  return `${count} ${word}${count === 1 ? '' : 's'}`;
}

/** What the undo confirmation says: how many trades go, and how many of them already carry the member's notes. */
function UndoQuestion({ batch }: { batch: ImportBatch }) {
  const detail = useImport(batch.id);
  if (detail.isPending) return <Spin aria-label="Loading the import" />;
  if (detail.isError) return <Alert type="error" role="alert" showIcon title={problem(detail.error)} />;
  const withNotes = detail.data.createdTradesWithNotes;
  return (
    <>
      <Typography.Paragraph>
        {`Undo the import of “${batch.fileName}”? This deletes the ${plural(detail.data.batch.createdCount, 'trade')} it created. Trades it only updated stay as they are.`}
      </Typography.Paragraph>
      {withNotes > 0 && (
        <Alert
          type="warning"
          showIcon
          title={`${plural(withNotes, 'created trade')} ${withNotes === 1 ? 'has' : 'have'} notes; they are deleted too.`}
        />
      )}
    </>
  );
}

/**
 * JRN-03: `/journal/imports`, the member's import batches with their counts, newest first, and "Undo", which deletes the
 * trades a batch created after a confirmation that names how many of them carry notes.
 */
export function ImportsPage() {
  usePageTitle('Imports');
  const { timeZone } = useTimeZone();
  const [page, setPage] = useState(0);
  const { data, isFetching, isError, error } = useImports(page, PAGE_SIZE);
  const undo = useUndoImport();
  const [undoing, setUndoing] = useState<ImportBatch | null>(null);

  function closeUndo() {
    undo.reset();
    setUndoing(null);
  }

  const columns: ColumnsType<ImportBatch> = [
    { title: 'Imported', dataIndex: 'createdAt', render: (value: string) => formatInZone(value, timeZone) },
    { title: 'Account', dataIndex: 'accountName' },
    {
      title: 'File',
      dataIndex: 'fileName',
      render: (name: string, row) => (
        <>
          {name} {row.undoneAt && <Tag>Undone</Tag>}
        </>
      ),
    },
    { title: 'Format', dataIndex: 'format', render: (value: ImportBatch['format']) => FORMAT_LABELS[value] },
    { title: 'New', dataIndex: 'createdCount' },
    { title: 'Updated', dataIndex: 'updatedCount' },
    { title: 'Refused', dataIndex: 'refusedCount' },
    {
      title: 'Actions',
      key: 'actions',
      render: (_: unknown, row) =>
        row.undoneAt ? null : (
          <Button size="small" danger aria-label={`Undo ${row.fileName}`} onClick={() => setUndoing(row)}>
            Undo
          </Button>
        ),
    },
  ];

  return (
    <>
      <Typography.Title level={2}>Imports</Typography.Title>
      <Typography.Paragraph>
        Import an MT5 history report from the Accounts page. Undoing an import deletes the trades it created.
      </Typography.Paragraph>
      {isError && <Alert type="error" role="alert" showIcon title={problem(error)} style={{ marginBottom: 16 }} />}
      <Table<ImportBatch>
        rowKey="id"
        columns={columns}
        dataSource={data?.items ?? []}
        loading={isFetching}
        locale={{ emptyText: 'No imports yet.' }}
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
        title="Undo import"
        okText="Undo import"
        open={undoing !== null}
        pending={undo.isPending}
        error={undo.error}
        onConfirm={() => undoing && undo.mutate(undoing.id, { onSuccess: closeUndo })}
        onCancel={closeUndo}
      >
        {undoing && <UndoQuestion batch={undoing} />}
      </ConfirmDialog>
    </>
  );
}
