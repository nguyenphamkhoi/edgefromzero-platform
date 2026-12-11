import type { components } from '../../shared/types/api';

/** The answer of `searchSite` (CMS-09): the trimmed query and the sections the scope asked for. */
export type SiteSearchResult = components['schemas']['SiteSearchResult'];

/** A Published Post that matched; `displayTitle` is a Gotcha's Error text, the title otherwise. */
export type SearchPostHit = components['schemas']['SearchPostHit'];

/** A visible forum Thread that matched (title and first post). */
export type SearchThreadHit = components['schemas']['SearchThreadHit'];

/** One piece of a snippet: plain text, `match` marks a part that matched the query. */
export type SnippetSegment = components['schemas']['SnippetSegment'];

/** What a search request covers: `all` answers both sections, the others page one section. */
export type SearchScope = 'posts' | 'forum' | 'all';

/** The two tabs of `/search/`. */
export type SearchTab = 'posts' | 'forum';

/** Hits a tab shows per page. */
export const SEARCH_PAGE_SIZE = 20;

/** The query's length after trimming, as the backend checks it. */
export const MIN_QUERY = 2;
export const MAX_QUERY = 100;
