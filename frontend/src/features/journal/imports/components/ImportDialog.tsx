import { Alert, Button, Form, Modal, Space, Table, Tag, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { Link } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { formatInZone } from '../../../../shared/time/zonedTime';
import { formatOffset, type TradingAccount } from '../../accounts/types';
import { useTimeZone } from '../../trades/api';
import { useImportReport } from '../api';
import { importFileSchema, type ImportFileData, type ImportFileValues } from '../schemas';
import { OUTCOME_COLORS, OUTCOME_LABELS, type ImportResult, type ImportRow } from '../types';

interface ImportDialogProps {
  account: TradingAccount;
  onClose: () => void;
}

/** The error codes whose `detail` is safe to show: it names the missing column or the limit. */
const DETAILED = new Set(['IMPORT_LAYOUT_UNKNOWN', 'IMPORT_FORMAT_UNKNOWN', 'IMPORT_FILE_TOO_LARGE']);

function ImportError({ error }: { error: unknown }) {
  const failure = error instanceof ApiError ? error : undefined;
  return (
    <Alert
      type="error"
      role="alert"
      showIcon
      title={failure ? failure.message : errorMessage(undefined)}
      description={failure && DETAILED.has(failure.code) ? failure.detail : undefined}
      style={{ marginBottom: 16 }}
    />
  );
}

/**
 * JRN-03: import an MT5 history report (HTML) or a CSV into one Trading account. "Check file" runs a dry run that writes
 * nothing and lists every row with its outcome; "Import n trades" sends the same file again and saves it. A report of
 * another login than the one imported into this account before asks "Import anyway" first.
 */
export function ImportDialog({ account, onClose }: ImportDialogProps) {
  const { timeZone } = useTimeZone();
  const importReport = useImportReport();
  const [checked, setChecked] = useState<ImportResult | null>(null);
  const [done, setDone] = useState<ImportResult | null>(null);
  const [confirmAccount, setConfirmAccount] = useState(false);
  const {
    control,
    handleSubmit,
    getValues,
    formState: { errors },
  } = useForm<ImportFileValues, unknown, ImportFileData>({
    resolver: zodResolver(importFileSchema),
    defaultValues: { file: null },
  });

  function check(values: ImportFileData) {
    setDone(null);
    setConfirmAccount(false);
    importReport.mutate(
      { accountId: account.id, file: values.file, dryRun: true, confirmAccount: false },
      { onSuccess: setChecked },
    );
  }

  function save() {
    const file = getValues('file');
    if (!(file instanceof File)) return;
    importReport.mutate(
      { accountId: account.id, file, dryRun: false, confirmAccount },
      {
        onSuccess: (result) => {
          setDone(result);
          setChecked(null);
        },
      },
    );
  }

  const toImport = checked ? checked.counts.created + checked.counts.updated : 0;
  const mismatch = checked?.loginMatches === false;
  const columns: ColumnsType<ImportRow> = [
    { title: 'Line', dataIndex: 'line', width: 70 },
    { title: 'Position', dataIndex: 'positionId', render: (value: string | null | undefined) => value ?? '—' },
    { title: 'Symbol', dataIndex: 'symbol', render: (value: string | null | undefined) => value ?? '—' },
    {
      title: 'Direction',
      dataIndex: 'direction',
      render: (value: ImportRow['direction']) => (value === 'LONG' ? 'Long' : value === 'SHORT' ? 'Short' : '—'),
    },
    {
      title: 'Opened',
      dataIndex: 'openedAt',
      render: (value: string | null | undefined) => (value ? formatInZone(value, timeZone) : '—'),
    },
    {
      title: 'Closed',
      dataIndex: 'closedAt',
      render: (value: string | null | undefined) => (value ? formatInZone(value, timeZone) : '—'),
    },
    { title: 'Volume', dataIndex: 'volume', render: (value: string | null | undefined) => value ?? '—' },
    {
      title: 'Outcome',
      dataIndex: 'outcome',
      render: (value: ImportRow['outcome']) => <Tag color={OUTCOME_COLORS[value]}>{OUTCOME_LABELS[value]}</Tag>,
    },
    { title: 'Reason', dataIndex: 'reason', render: (value: string | null | undefined) => value ?? '' },
  ];

  const footer = done ? (
    <Button type="primary" onClick={onClose}>
      Close
    </Button>
  ) : (
    <Space>
      <Button onClick={onClose}>Cancel</Button>
      <Button
        loading={importReport.isPending && importReport.variables?.dryRun === true}
        onClick={() => void handleSubmit(check)()}
      >
        Check file
      </Button>
      {checked && (
        <Button
          type="primary"
          disabled={toImport === 0 || (mismatch && !confirmAccount)}
          loading={importReport.isPending && importReport.variables?.dryRun === false}
          onClick={save}
        >
          {`Import ${toImport} ${toImport === 1 ? 'trade' : 'trades'}`}
        </Button>
      )}
    </Space>
  );

  return (
    <Modal
      title={`Import report into ${account.name}`}
      open
      width={1000}
      footer={footer}
      onCancel={onClose}
      destroyOnHidden
    >
      <Typography.Paragraph>
        Choose an MT5 history report saved as HTML (English terminal) or a CSV with the same column names. Only closed
        positions are imported; a position imported before is updated in its execution only.
      </Typography.Paragraph>
      <Typography.Paragraph>
        Report times are read as server time <strong>{formatOffset(account.serverUtcOffsetMinutes)}</strong> (this
        account&apos;s setting) and saved in UTC. If the report is from the other daylight-saving season, change the
        account&apos;s server time first.
      </Typography.Paragraph>
      {importReport.error && <ImportError error={importReport.error} />}
      {done ? (
        <Alert
          type="success"
          role="status"
          showIcon
          title={`Imported: ${done.counts.created} new, ${done.counts.updated} updated, ${done.counts.refused} refused.`}
          description={<Link to="/journal/imports">See your imports</Link>}
        />
      ) : (
        <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(check)(e)}>
          <Controller
            name="file"
            control={control}
            render={({ field }) => (
              <Form.Item
                label="Report file"
                htmlFor="import-file"
                validateStatus={errors.file ? 'error' : ''}
                help={errors.file?.message}
              >
                <input
                  id="import-file"
                  type="file"
                  accept=".html,.htm,.csv,text/html,text/csv"
                  aria-invalid={!!errors.file}
                  onBlur={field.onBlur}
                  onChange={(event) => {
                    setChecked(null);
                    setConfirmAccount(false);
                    importReport.reset();
                    field.onChange(event.target.files?.[0] ?? null);
                  }}
                />
              </Form.Item>
            )}
          />
        </Form>
      )}
      {checked && (
        <>
          <Typography.Paragraph>
            {`${checked.counts.created} new, ${checked.counts.updated} to update, ${checked.counts.refused} refused.`}
          </Typography.Paragraph>
          {mismatch && (
            <Alert
              type="warning"
              role="alert"
              showIcon
              title="This report is of another MT5 login than the one imported into this account before."
              description="Import it only if it really belongs to this account."
              action={
                <Button size="small" disabled={confirmAccount} onClick={() => setConfirmAccount(true)}>
                  {confirmAccount ? 'Will import anyway' : 'Import anyway'}
                </Button>
              }
              style={{ marginBottom: 16 }}
            />
          )}
          <Table<ImportRow>
            rowKey="line"
            size="small"
            columns={columns}
            dataSource={checked.rows}
            pagination={{ pageSize: 10, hideOnSinglePage: true, showSizeChanger: false }}
          />
        </>
      )}
    </Modal>
  );
}
