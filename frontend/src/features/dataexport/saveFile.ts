import type { ExportFile } from './types';

const REVOKE_DELAY_MS = 10_000;

/** Hands the ZIP to the browser as a file download. */
export function saveFile(file: ExportFile): void {
  const url = URL.createObjectURL(new Blob([file.data], { type: 'application/zip' }));
  const link = document.createElement('a');
  link.href = url;
  link.download = file.filename;
  document.body.appendChild(link);
  link.click();
  link.remove();
  // Some browsers start reading the blob after click() returns; revoking at once can cancel the download.
  setTimeout(() => URL.revokeObjectURL(url), REVOKE_DELAY_MS);
}
