import type { components } from '../../../shared/types/api';

/** The member's journal settings (`getJournalSettings`): the defaults until they save their own. */
export type JournalSettings = components['schemas']['JournalSettingsView'];
export type SaveJournalSettingsRequest = components['schemas']['SaveJournalSettingsRequest'];
