/** An unsigned token whose payload holds the given claims; enough for the SPA, which never checks signatures. */
export function fakeToken(claims: Record<string, unknown>): string {
  const json = JSON.stringify(claims);
  const body = btoa(String.fromCharCode(...new TextEncoder().encode(json)))
    .replace(/\+/g, '-')
    .replace(/\//g, '_')
    .replace(/=+$/, '');
  return `h.${body}.s`;
}
