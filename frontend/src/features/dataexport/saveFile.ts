import type { ExportFile } from './types';

/** Hands the ZIP to the browser as a file download. */
export function saveFile(file: ExportFile): void {
  const url = URL.createObjectURL(new Blob([file.data], { type: 'application/zip' }));
  const link = document.createElement('a');
  link.href = url;
  link.download = file.filename;
  document.body.appendChild(link);
  link.click();
  link.remove();
  URL.revokeObjectURL(url);
}
