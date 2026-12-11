import type { components } from '../../shared/types/api';

/** A Site page for every visitor (`readSitePage`, CMS-18): the stored sanitized HTML as it is. */
export type PublicSitePage = components['schemas']['PublicSitePageView'];

/** The fixed Site pages, in footer order. The footer reads this list, so its links never wait for the API. */
export const SITE_PAGES = [
  { slug: 'about', title: 'About', path: '/about/' },
  { slug: 'privacy', title: 'Privacy policy', path: '/privacy/' },
  { slug: 'terms', title: 'Terms', path: '/terms/' },
] as const;

export type SitePageSlug = (typeof SITE_PAGES)[number]['slug'];
