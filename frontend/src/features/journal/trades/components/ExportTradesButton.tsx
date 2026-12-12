import { Alert, Button } from 'antd';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useExportTrades, type TradesCsv } from '../api';
import type { TradeFilter } from '../types';

const REVOKE_DELAY_MS = 10_000;

/** Hands the CSV to the browser as a file download under the server's file name. */
function saveCsv(file: TradesCsv): void {
  const url = URL.createObjectURL(new Blob([file.data], { type: 'text/csv;charset=utf-8' }));
  const link = document.createElement('a');
  link.href = url;
  link.download = file.filename;
  document.body.appendChild(link);
  link.click();
  link.remove();
  // Some browsers start reading the blob after click() returns; revoking at once can cancel the download.
  setTimeout(() => URL.revokeObjectURL(url), REVOKE_DELAY_MS);
}

/** JRN-14: "Export CSV" on the trade list, for the Trades of the list's current filter (any status). */
export function ExportTradesButton({ filter }: { filter: TradeFilter }) {
  const exportTrades = useExportTrades();
  const error = exportTrades.error;

  return (
    <>
      <Button loading={exportTrades.isPending} onClick={() => exportTrades.mutate(filter, { onSuccess: saveCsv })}>
        Export CSV
      </Button>
      {exportTrades.isError && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={error instanceof ApiError ? error.message : errorMessage(undefined)}
        />
      )}
    </>
  );
}
