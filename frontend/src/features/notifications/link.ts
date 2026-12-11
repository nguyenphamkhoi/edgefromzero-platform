/**
 * True for a site-relative path (`/forum/t/7`), the only kind of link the server writes on a notification. Checked again
 * here so the bell can never send the member to another site (`//host`, `/\host`, `https://…`).
 */
export function isSiteLink(link: string): boolean {
  return link.startsWith('/') && !link.startsWith('//') && !link.includes('\\');
}
