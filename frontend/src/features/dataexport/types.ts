import type { components } from '../../shared/types/api';

type Schemas = components['schemas'];

export type ExportRequested = Schemas['ExportRequestedResponse'];
export type DataExportRow = Schemas['ExportResponse'];
export type DownloadExportRequest = Schemas['DownloadExportRequest'];
export type ExportStatus = DataExportRow['status'];

/** The ZIP of a download: its bytes and the name the server suggested. */
export interface ExportFile {
  data: ArrayBuffer;
  filename: string;
}
