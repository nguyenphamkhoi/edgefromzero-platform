import type { components } from '../../../shared/types/api';

/** A Category as Administrators see it (`listAdminCategories`): the public fields plus `position` and `version`. */
export type AdminCategory = components['schemas']['AdminCategoryView'];
export type CreateCategoryRequest = components['schemas']['CreateCategoryRequest'];
export type UpdateCategoryRequest = components['schemas']['UpdateCategoryRequest'];
export type WhoCanStart = AdminCategory['whoCanStart'];

export const WHO_CAN_START_LABELS: Record<WhoCanStart, string> = {
  EVERYONE: 'Every member',
  STAFF: 'Staff only',
};
