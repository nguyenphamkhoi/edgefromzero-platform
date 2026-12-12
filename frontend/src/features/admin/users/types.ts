import type { components, operations } from '../../../shared/types/api';

export type UserPage = components['schemas']['UserPage'];
export type UserListItem = components['schemas']['UserListItem'];
export type UserDetail = components['schemas']['UserDetail'];
export type SessionInfo = components['schemas']['SessionInfo'];
export type OauthLinkInfo = components['schemas']['OauthLinkInfo'];
export type SanctionEntry = components['schemas']['SanctionEntry'];
export type UserQuery = NonNullable<operations['searchUsers']['parameters']['query']>;
export type SanctionRequest = components['schemas']['SanctionRequest'];
export type TrustLevelRequest = components['schemas']['TrustLevelRequest'];
export type TrustLevelResponse = components['schemas']['TrustLevelResponse'];

export const ROLES = ['ADMIN', 'MODERATOR', 'AUTHOR', 'MEMBER'] as const;
export const STATUSES = ['PENDING_VERIFICATION', 'ACTIVE', 'DELETION_SCHEDULED', 'DELETED'] as const;
export const SANCTION_FILTERS = ['BANNED', 'MUTED'] as const;
export const TRUST_LEVELS = [0, 1, 2, 3] as const;
