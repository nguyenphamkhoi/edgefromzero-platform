import type { components } from '../../../shared/types/api';

/** A Trade's screenshot (`listTradeImages`): a private file loaded through `contentPath`, or a TradingView link. */
export type TradeImage = components['schemas']['TradeImageView'];
export type ImageStage = TradeImage['stage'];
export type AddTradeImageLinkRequest = components['schemas']['AddTradeImageLinkRequest'];
export type UpdateTradeImageRequest = components['schemas']['UpdateTradeImageRequest'];
/** The member's journal image usage and quota, in bytes (`getJournalStorage`). */
export type JournalStorage = components['schemas']['JournalStorageView'];
/** Whether the server reads chart images (`getChartReaderStatus`, JRN-07). */
export type ChartReaderStatus = components['schemas']['ChartReaderStatusView'];
/** A chart reading (`readTradeImage`, JRN-07): each field is absent when nothing was read; never stored. */
export type ChartReading = components['schemas']['ChartReadingView'];
export type ChartReadingFields = components['schemas']['ChartReadingFields'];
/** One value read: as text, how sure (0–1) and the text it came from. */
export type ChartReadValue = components['schemas']['ChartReadValue'];

/** The stages in the order the panel shows them. */
export const STAGES: readonly ImageStage[] = ['BEFORE_ENTRY', 'AT_ENTRY', 'AT_EXIT', 'REVIEW'];

export const STAGE_LABELS: Record<ImageStage, string> = {
  BEFORE_ENTRY: 'Before entry',
  AT_ENTRY: 'At entry',
  AT_EXIT: 'At exit',
  REVIEW: 'Review',
};

const MEGABYTE = 1024 * 1024;

/** Bytes as whole megabytes, one decimal below 10 MB ("0.4 MB", "12 MB"). */
export function formatMegabytes(bytes: number): string {
  const megabytes = bytes / MEGABYTE;
  return megabytes < 10
    ? `${(Math.round(megabytes * 10) / 10).toString()} MB`
    : `${Math.round(megabytes).toString()} MB`;
}
