import type { components } from '../../../shared/types/api';

/** A Weekly review as its owner reads it (`getMyWeeklyReview`): the week's snapshot, the notes and the completion. */
export type WeeklyReview = components['schemas']['WeeklyReviewResponse'];
export type WeeklyReviewPage = components['schemas']['WeeklyReviewPage'];
export type WeeklyReviewSummary = components['schemas']['WeeklyReviewSummary'];
export type WeeklyReviewFigures = components['schemas']['WeeklyReviewFigures'];
export type WeeklyReviewTopMistake = components['schemas']['WeeklyReviewTopMistake'];
/** The best or worst Trade of the week; `gone` once the Trade was deleted. */
export type WeeklyReviewTrade = components['schemas']['WeeklyReviewTrade'];
export type CreateWeeklyReviewRequest = components['schemas']['CreateWeeklyReviewRequest'];
export type UpdateWeeklyReviewRequest = components['schemas']['UpdateWeeklyReviewRequest'];
