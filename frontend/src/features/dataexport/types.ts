import type { components } from '../../shared/types/api';

type Schemas = components['schemas'];

// The generated types mark every field optional (the OpenAPI document has no `required` lists yet). The server always
// sends these fields; only the ones named in the second type can be empty (null or absent).
type Always<T, Empty extends keyof T> = Required<Omit<T, Empty>> & Pick<T, Empty>;

export type ExportRequested = Required<Schemas['ExportRequestedResponse']>;
export type DataExportRow = Always<Schemas['ExportResponse'], 'readyAt' | 'expiresAt'>;
export type DownloadExportRequest = Required<Schemas['DownloadExportRequest']>;
export type ExportStatus = DataExportRow['status'];

/** The ZIP of a download: its bytes and the name the server suggested. */
export interface ExportFile {
  data: ArrayBuffer;
  filename: string;
}
