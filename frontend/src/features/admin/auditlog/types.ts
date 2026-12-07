import type { components, operations } from '../../../shared/types/api';

export type AuditLogPage = components['schemas']['AuditLogResponse'];
export type AuditLogItem = components['schemas']['AuditLogItem'];
export type AuditLogQuery = NonNullable<operations['list']['parameters']['query']>;
