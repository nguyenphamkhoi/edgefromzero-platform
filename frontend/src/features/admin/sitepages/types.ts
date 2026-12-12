import type { components } from '../../../shared/types/api';

/** A Site page for its editor (`findSitePageForEdit`, `saveSitePage`, CMS-18), with the `version` a save sends back. */
export type SitePageView = components['schemas']['SitePageView'];
/** One row of `listSitePages`: always the three pages. */
export type SitePageListItem = components['schemas']['SitePageListItem'];
export type SaveSitePageRequest = components['schemas']['SaveSitePageRequest'];
