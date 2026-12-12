import type { components, operations } from '../../../shared/types/api';

/** The post's Author, or `null` when the account was deleted (shown as the site). */
export type PostAuthor = components['schemas']['AuthorView'];
export type PostView = components['schemas']['PostView'];
export type PostListItem = components['schemas']['PostListItem'];
export type PostPage = components['schemas']['PostPage'];
export type CreatePostRequest = components['schemas']['CreatePostRequest'];
export type EditPostRequest = components['schemas']['EditPostRequest'];
export type ApprovePostRequest = components['schemas']['ApprovePostRequest'];
export type SendBackPostRequest = components['schemas']['SendBackPostRequest'];
export type PostQuery = NonNullable<operations['searchStaffPosts']['parameters']['query']>;
export type RevisionPage = components['schemas']['RevisionPage'];
export type RevisionListItem = components['schemas']['RevisionListItem'];
export type RevisionView = components['schemas']['RevisionView'];
export type RestorePostRevisionRequest = components['schemas']['RestorePostRevisionRequest'];
export type RevisionQuery = NonNullable<operations['listPostRevisions']['parameters']['query']>;
export type PostImageView = components['schemas']['PostImageView'];
export type PostImageQuery = NonNullable<operations['listRecentPostImages']['parameters']['query']>;
/** A new Preview link (`sharePostPreview`, CMS-15): the URL holds the token, shown once. */
export type PreviewLink = components['schemas']['PreviewLink'];
export type RevisionReason = RevisionListItem['reason'];
export type PostKind = PostView['kind'];
export type PostStatus = PostView['status'];
export type PostScope = NonNullable<PostQuery['scope']>;

export const POST_KINDS = ['article', 'show-notes', 'gotcha'] as const satisfies readonly PostKind[];
export const POST_STATUSES = [
  'DRAFT',
  'IN_REVIEW',
  'SCHEDULED',
  'PUBLISHED',
  'UNPUBLISHED',
] as const satisfies readonly PostStatus[];

export const STATUS_LABELS: Record<PostStatus, string> = {
  DRAFT: 'Draft',
  IN_REVIEW: 'In review',
  SCHEDULED: 'Scheduled',
  PUBLISHED: 'Published',
  UNPUBLISHED: 'Unpublished',
};

/** CMS-02: an In review or Scheduled post cannot be edited (`409 POST_NOT_EDITABLE`). */
export function isLocked(status: PostStatus): boolean {
  return status === 'IN_REVIEW' || status === 'SCHEDULED';
}

export const KIND_LABELS: Record<PostKind, string> = {
  article: 'Article',
  'show-notes': 'Show notes',
  gotcha: 'Gotcha',
};

/** CMS-03: why a Revision was written. */
export const REASON_LABELS: Record<RevisionReason, string> = {
  SUBMIT: 'Submitted',
  EDIT_PUBLISHED: 'Live edit',
  RESTORE: 'Restored',
  PREVIEW: 'Preview',
  IMPORT: 'Imported',
};

/** Shown where a post's Author was deleted. */
export const SITE_AUTHOR = 'EdgeFromZero';
