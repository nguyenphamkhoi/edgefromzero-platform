import type { components } from '../../../shared/types/api';

/** One row of `listEmailTemplates` (NTF-08): `edited` is true when the text differs from the seed files. */
export type EmailTemplateListItem = components['schemas']['EmailTemplateListItem'];
/** A template for its editor (`getEmailTemplate`, `updateEmailTemplate`), with the `version` a save sends back. */
export type EmailTemplateView = components['schemas']['EmailTemplateView'];
export type SaveEmailTemplateRequest = components['schemas']['SaveEmailTemplateRequest'];
export type PreviewEmailTemplateRequest = components['schemas']['PreviewEmailTemplateRequest'];
/** The unsaved text rendered with sample values (`previewEmailTemplate`); nothing is sent. */
export type EmailTemplatePreview = components['schemas']['EmailTemplatePreview'];
