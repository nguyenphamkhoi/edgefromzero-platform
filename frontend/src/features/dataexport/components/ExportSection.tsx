import { Alert, Button, Typography } from 'antd';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import { useMyExports, useRequestExport } from '../api';
import type { DataExportRow } from '../types';

function formatDateTime(iso: string): string {
  return new Date(iso).toLocaleString('en-GB', { dateStyle: 'long', timeStyle: 'short' });
}

function describe(row: DataExportRow): string {
  switch (row.status) {
    case 'REQUESTED':
      return 'Being prepared';
    case 'READY':
      return row.expiresAt
        ? `Ready: the link was emailed to you and works until ${formatDateTime(row.expiresAt)}`
        : 'Ready: the link was emailed to you';
    case 'EXPIRED':
      return 'Expired or already downloaded';
    case 'FAILED':
      return 'Failed: you can ask again';
  }
}

/** The "Export my data" section of the privacy page (IDN-12). */
export function ExportSection() {
  const exports = useMyExports();
  const request = useRequestExport();
  const building = exports.data?.some((row) => row.status === 'REQUESTED') ?? false;
  const failure = request.error;

  return (
    <section aria-labelledby="export-heading" style={{ marginBottom: 24 }}>
      <Typography.Title level={4} id="export-heading">
        Export my data
      </Typography.Title>
      <Typography.Paragraph>
        Get one ZIP file with everything we hold about you. We build it in the background and email you a link that
        works once and for 24 hours. You can ask for one export every 24 hours.
      </Typography.Paragraph>
      <Button type="primary" onClick={() => request.mutate()} loading={request.isPending} disabled={building}>
        Request an export
      </Button>
      {request.isSuccess && (
        <Alert
          type="success"
          role="status"
          showIcon
          title="We are preparing your export. We will email you the link, usually within a minute."
          style={{ marginTop: 16 }}
        />
      )}
      {failure && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={failure instanceof ApiError ? failure.message : errorMessage(undefined)}
          style={{ marginTop: 16 }}
        />
      )}
      <Typography.Title level={5} style={{ marginTop: 24 }}>
        Your requests
      </Typography.Title>
      {exports.isPending && <PageSpinner />}
      {exports.isError && <Alert type="error" role="alert" showIcon title={errorMessage(undefined)} />}
      {exports.data && exports.data.length === 0 && <Typography.Paragraph>No requests yet.</Typography.Paragraph>}
      {exports.data && exports.data.length > 0 && (
        <ul aria-label="Your export requests">
          {exports.data.map((row) => (
            <li key={row.id}>
              <strong>{formatDateTime(row.requestedAt)}</strong>: {describe(row)}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
