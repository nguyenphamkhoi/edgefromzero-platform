import type { components, operations } from '../../../shared/types/api';

/**
 * The post's Author, or `null` when the account was deleted (shown as the site). The generated `AuthorView` came out as
 * `null` (the nullable record's schema type), so its fields are written here from the OpenAPI document's properties.
 */
export interface PostAuthor {
  id: string;
  handle: string;
  displayName: string;
  avatarUrl?: string | null;
}

type WithAuthor<T> = Omit<T, 'author'> & { author?: PostAuthor | null };

export type PostView = WithAuthor<components['schemas']['PostView']>;
export type PostListItem = WithAuthor<components['schemas']['PostListItem']>;
export type PostPage = Omit<components['schemas']['PostPage'], 'items'> & { items: PostListItem[] };
export type CreatePostRequest = components['schemas']['CreatePostRequest'];
export type EditPostRequest = components['schemas']['EditPostRequest'];
export type PostQuery = NonNullable<operations['searchStaffPosts']['parameters']['query']>;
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

export const KIND_LABELS: Record<PostKind, string> = {
  article: 'Article',
  'show-notes': 'Show notes',
  gotcha: 'Gotcha',
};

/** Shown where a post's Author was deleted. */
export const SITE_AUTHOR = 'EdgeFromZero';
