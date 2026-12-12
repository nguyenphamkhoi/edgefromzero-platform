import type { components } from '../../../shared/types/api';

/** One Series file of the Import bundle (`importOldSiteSeries`). */
export type ImportSeriesRequest = components['schemas']['ImportSeriesRequest'];
export type SeriesFile = components['schemas']['SeriesFile'];
export type SeriesImportResult = components['schemas']['SeriesImportResult'];
export type SeriesImportItem = components['schemas']['SeriesImportItem'];
/** One post of the Import bundle as the server takes it (`importOldSitePost`); the image files go as separate parts. */
export type ImportPostRequest = components['schemas']['ImportPostRequest'];
export type BundleImage = components['schemas']['BundleImage'];
export type PostImportResult = components['schemas']['PostImportResult'];
export type ImportOutcome = PostImportResult['outcome'];
export type ImportedTopic = components['schemas']['ImportedTopic'];

/** `bundle.json` of the Import bundle (`scripts/import-blog/build-bundle.mjs`, format version 1). */
export interface Bundle {
  formatVersion: number;
  sourceCommit: string | null;
  series: SeriesFile[];
  posts: ImportPostRequest[];
}

/** One row of the outcome table: a Series, a post, or a post whose request failed (`ERROR`). */
export interface ImportRow {
  key: string;
  kind: 'Series' | 'Post';
  slug: string;
  outcome: ImportOutcome | 'ERROR';
  reasons: string[];
  warnings: string[];
  topics: ImportedTopic[];
}
