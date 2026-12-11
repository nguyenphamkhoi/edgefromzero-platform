import type { components } from '../../../shared/types/api';

/** A row of the Authors' Series list (`listSeries`, CMS-04): `lessonCount` counts Drafts too. */
export type SeriesListItem = components['schemas']['SeriesListItem'];
export type SeriesListPage = components['schemas']['SeriesListPage'];
/** A Series with every Lesson in order, Drafts included, each with its post's status (`viewSeries`). */
export type SeriesDetail = components['schemas']['SeriesDetail'];
export type SeriesLesson = components['schemas']['SeriesLessonView'];
export type CreateSeriesRequest = components['schemas']['CreateSeriesRequest'];
export type EditSeriesRequest = components['schemas']['EditSeriesRequest'];
export type SeriesStatus = SeriesDetail['status'];

export const SERIES_STATUS_LABELS: Record<SeriesStatus, string> = { ongoing: 'Ongoing', completed: 'Completed' };
