import { Alert, Button, Checkbox, Descriptions, Form, Space, Table, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { Link } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { useImportKitSubscribers } from '../api';
import { kitImportSchema, type KitImportFormData, type KitImportFormValues } from '../schemas';
import type { KitImportRefusedRow, KitImportResult } from '../types';

/** The error codes whose `detail` is safe to show: it names the missing column or the limit, never an address. */
const DETAILED = new Set(['NEWSLETTER_IMPORT_INVALID', 'NEWSLETTER_IMPORT_TOO_LARGE']);

const refusedColumns: ColumnsType<KitImportRefusedRow> = [
  { title: 'Line', dataIndex: 'line', width: 90 },
  { title: 'Reason', dataIndex: 'reason' },
];

function ImportError({ error }: { error: unknown }) {
  const failure = error instanceof ApiError ? error : undefined;
  const title =
    failure?.status === 413 ? 'The file is larger than 10 MB.' : failure ? failure.message : errorMessage(undefined);
  return (
    <Alert
      type="error"
      role="alert"
      showIcon
      title={title}
      description={failure && DETAILED.has(failure.code) ? failure.detail : undefined}
      style={{ marginBottom: 16 }}
    />
  );
}

/** The counts of a dry run or an import, each data row counted once, and the refused rows by line. */
function ImportCounts({ result }: { result: KitImportResult }) {
  const verb = result.dryRun ? 'would be' : 'were';
  return (
    <>
      <Descriptions
        size="small"
        bordered
        column={1}
        style={{ marginBottom: 16 }}
        items={[
          { key: 'rows', label: 'Rows in the file', children: result.rows },
          { key: 'confirmed', label: `Confirmed subscribers that ${verb} added`, children: result.confirmedCreated },
          {
            key: 'unsubscribed',
            label: `Unsubscribed addresses that ${verb} kept (never mailed)`,
            children: result.unsubscribedCreated,
          },
          { key: 'pending', label: 'Pending subscribers that take the Kit status', children: result.pendingUpgraded },
          { key: 'existing', label: 'Already subscribed here, left as they are', children: result.existingUnchanged },
          { key: 'skipped', label: 'Never confirmed in Kit, skipped', children: result.skippedUnconfirmed },
          { key: 'duplicates', label: 'Duplicate rows merged', children: result.duplicatesMerged },
          { key: 'refused', label: 'Refused rows', children: result.refusedCount },
        ]}
      />
      {result.refusedCount > 0 && (
        <>
          <Typography.Title level={4}>Refused rows</Typography.Title>
          {result.refusedCount > result.refused.length && (
            <Typography.Paragraph>
              {`The first ${result.refused.length} of ${result.refusedCount} refused rows are listed.`}
            </Typography.Paragraph>
          )}
          <Table<KitImportRefusedRow>
            rowKey="line"
            size="small"
            columns={refusedColumns}
            dataSource={result.refused}
            pagination={{ pageSize: 20, hideOnSinglePage: true, showSizeChanger: false }}
          />
        </>
      )}
    </>
  );
}

function NewsletterImportContent() {
  const importKit = useImportKitSubscribers();
  const [checked, setChecked] = useState<KitImportResult | null>(null);
  const [done, setDone] = useState<KitImportResult | null>(null);
  const {
    control,
    handleSubmit,
    getValues,
    formState: { errors },
  } = useForm<KitImportFormValues, unknown, KitImportFormData>({
    resolver: zodResolver(kitImportSchema),
    defaultValues: { file: null, assumeConfirmed: false },
  });

  /** A new file or a changed checkbox needs a new dry run before "Import". */
  function changed() {
    setChecked(null);
    setDone(null);
    importKit.reset();
  }

  function dryRun(values: KitImportFormData) {
    setDone(null);
    importKit.mutate(
      { file: values.file, dryRun: true, assumeConfirmed: values.assumeConfirmed },
      { onSuccess: setChecked },
    );
  }

  function save() {
    const { file, assumeConfirmed } = getValues();
    if (!(file instanceof File)) return;
    importKit.mutate(
      { file, dryRun: false, assumeConfirmed },
      {
        onSuccess: (result) => {
          setDone(result);
          setChecked(null);
        },
      },
    );
  }

  return (
    <>
      <Typography.Paragraph>
        Upload the subscriber export from Kit (CSV, all states, at most 10 MB). The import reads the email, status and
        date columns by name and ignores the others. Confirmed Kit subscribers become confirmed subscribers here;
        unsubscribed, bounced and blocked ones are kept so they are never mailed; unconfirmed ones are skipped. Nobody
        is emailed. Run a dry run first: it shows what the import would do and stores nothing.
      </Typography.Paragraph>
      {importKit.error && <ImportError error={importKit.error} />}
      <Form layout="vertical" noValidate onSubmitCapture={(e) => void handleSubmit(dryRun)(e)}>
        <Controller
          name="file"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Kit export (CSV)"
              htmlFor="kit-import-file"
              validateStatus={errors.file ? 'error' : ''}
              help={errors.file?.message}
            >
              <input
                id="kit-import-file"
                type="file"
                accept=".csv,text/csv"
                aria-invalid={!!errors.file}
                onBlur={field.onBlur}
                onChange={(event) => {
                  changed();
                  field.onChange(event.target.files?.[0] ?? null);
                }}
              />
            </Form.Item>
          )}
        />
        <Controller
          name="assumeConfirmed"
          control={control}
          render={({ field }) => (
            <Form.Item extra="Only for an export of active subscribers without a status column: every row is read as confirmed. A status column is always read.">
              <Checkbox
                checked={field.value}
                onChange={(event) => {
                  changed();
                  field.onChange(event.target.checked);
                }}
              >
                Assume every row is confirmed
              </Checkbox>
            </Form.Item>
          )}
        />
        <Space>
          <Button htmlType="submit" loading={importKit.isPending && importKit.variables?.dryRun === true}>
            Dry run
          </Button>
          <Button
            type="primary"
            disabled={checked === null}
            loading={importKit.isPending && importKit.variables?.dryRun === false}
            onClick={save}
          >
            Import
          </Button>
        </Space>
      </Form>
      {checked && (
        <div style={{ marginTop: 24 }}>
          <Typography.Title level={3}>Dry run: nothing was stored</Typography.Title>
          <ImportCounts result={checked} />
        </div>
      )}
      {done && (
        <div style={{ marginTop: 24 }}>
          <Alert
            type="success"
            role="status"
            showIcon
            title={`Imported: ${done.confirmedCreated} confirmed and ${done.unsubscribedCreated} unsubscribed added, ${done.pendingUpgraded} pending updated.`}
            description={<Link to="/admin/newsletter">Back to the newsletter</Link>}
            style={{ marginBottom: 16 }}
          />
          <ImportCounts result={done} />
        </div>
      )}
    </>
  );
}

/** `/admin/newsletter/import` (MIG-04): the Kit subscriber export, dry run first, then the import. */
export function NewsletterImportPage() {
  usePageTitle('Import subscribers from Kit');
  return (
    <div style={{ maxWidth: 1000 }}>
      <Typography.Title level={2}>Import subscribers from Kit</Typography.Title>
      <Can perm="NEWSLETTER_SEND" fallback={<Alert type="warning" showIcon title="You may not import subscribers." />}>
        <NewsletterImportContent />
      </Can>
    </div>
  );
}
