/** An emailed link is `/<page>#token=<token>`: the fragment never reaches a server log or a Referer header. */
export function tokenFromHash(hash: string): string {
  return new URLSearchParams(hash.startsWith('#') ? hash.slice(1) : hash).get('token') ?? '';
}
