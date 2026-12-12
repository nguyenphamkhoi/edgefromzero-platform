import type { components } from '../../../shared/types/api';

/** One site setting as the settings page reads it (`readSettings`): the effective value and the default. */
export type SettingView = components['schemas']['SettingView'];
export type SiteSettingsResponse = components['schemas']['SiteSettingsResponse'];
export type UpdateSiteSettingsRequest = components['schemas']['UpdateSiteSettingsRequest'];
export type SettingGroup = SettingView['group'];

/** The tabs of the settings page, in order. */
export const GROUP_LABELS: Record<SettingGroup, string> = {
  SITE: 'Site',
  REGISTRATION: 'Registration',
  TRUST_LEVELS: 'Trust levels',
  FORUM_LIMITS: 'Forum limits',
  QUOTAS: 'Quotas',
};
