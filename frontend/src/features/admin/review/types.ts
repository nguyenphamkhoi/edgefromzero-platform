import type { components, operations } from '../../../shared/types/api';

export type ReviewQueuePage = components['schemas']['ReviewQueuePage'];
export type ReviewQueueItem = components['schemas']['ReviewQueueItem'];
export type ReviewItemView = components['schemas']['ReviewItemView'];
export type ReviewPost = components['schemas']['ReviewPost'];
export type ReviewBase = components['schemas']['ReviewBase'];
export type ReviewQueueQuery = NonNullable<operations['listReviewQueue']['parameters']['query']>;
