import type { components } from '../../../shared/types/api';

/** A dry run (no `batch`) or an import (with its `batch`): every row's outcome (JRN-03). */
export type ImportResult = components['schemas']['ImportResult'];
export type ImportRow = components['schemas']['ImportRowView'];
export type ImportBatch = components['schemas']['ImportBatchView'];
export type ImportBatchPage = components['schemas']['ImportBatchPage'];
export type ImportDetail = components['schemas']['ImportDetail'];
export type UndoResult = components['schemas']['UndoResult'];
export type RowOutcome = ImportRow['outcome'];
export type ImportFormat = ImportBatch['format'];

export const OUTCOME_LABELS: Record<RowOutcome, string> = { CREATE: 'New', UPDATE: 'Update', REFUSED: 'Refused' };
export const OUTCOME_COLORS: Record<RowOutcome, string> = { CREATE: 'green', UPDATE: 'blue', REFUSED: 'red' };
export const FORMAT_LABELS: Record<ImportFormat, string> = { MT5_HTML: 'MT5 report (HTML)', CSV: 'CSV' };
