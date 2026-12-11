import type { components } from '../../shared/types/api';

/** A Category on the public `/forum` list (`listPublicCategories`); `latest` is absent while it has no visible thread. */
export type ForumCategory = components['schemas']['CategoryView'];
export type LatestThread = components['schemas']['LatestThread'];
