/** One entry of the journal's side menu. */
export interface JournalMenuEntry {
  path: string;
  label: string;
}

/**
 * The journal's side menu (decision 33), in display order. A later journal feature adds its page here and its route in
 * `app/groups/journal.tsx`.
 */
export const JOURNAL_MENU: readonly JournalMenuEntry[] = [
  { path: '/journal', label: 'Home' },
  { path: '/journal/trades', label: 'Trades' },
  { path: '/journal/analytics', label: 'Analytics' },
  { path: '/journal/reviews', label: 'Weekly reviews' },
  { path: '/journal/accounts', label: 'Accounts' },
  { path: '/journal/instruments', label: 'Instruments' },
  { path: '/journal/setups', label: 'Setups' },
  { path: '/journal/imports', label: 'Imports' },
  { path: '/journal/settings', label: 'Settings' },
  { path: '/journal/mistakes', label: 'Mistakes' },
  { path: '/journal/shares', label: 'Shared trades' },
];

/** The entry whose path is the longest prefix of the current path, so a detail page keeps its section selected. */
export function selectedJournalPath(pathname: string): string {
  const matches = JOURNAL_MENU.filter((entry) => pathname === entry.path || pathname.startsWith(`${entry.path}/`));
  return matches.reduce((best, entry) => (entry.path.length > best.length ? entry.path : best), '/journal');
}
