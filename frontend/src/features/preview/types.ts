import type { components } from '../../shared/types/api';

/** One Revision of a Post as a Preview link shows it (`readPostPreview`, CMS-15). */
export type PostPreview = components['schemas']['PostPreview'];

/** The body of `readPostPreview`: the token from the link's fragment. */
export type ReadPostPreviewRequest = components['schemas']['ReadPostPreviewRequest'];
