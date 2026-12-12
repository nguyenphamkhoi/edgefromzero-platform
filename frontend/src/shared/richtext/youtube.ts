/** A YouTube video id: exactly 11 characters of `[A-Za-z0-9_-]` (the server's sanitizer checks the same). */
export const YOUTUBE_ID = /^[A-Za-z0-9_-]{11}$/;

const HOSTS = new Set([
  'youtube.com',
  'www.youtube.com',
  'm.youtube.com',
  'youtube-nocookie.com',
  'www.youtube-nocookie.com',
]);

/**
 * The video id of a YouTube link (`watch?v=`, `youtu.be/`, `embed/`, `shorts/`, `live/`) or of a bare id; `undefined` for
 * anything else.
 */
export function parseYouTubeId(input: string): string | undefined {
  const text = input.trim();
  if (YOUTUBE_ID.test(text)) return text;
  let url: URL;
  try {
    url = new URL(text);
  } catch {
    return undefined;
  }
  if (url.protocol !== 'https:' && url.protocol !== 'http:') return undefined;
  let id: string | null | undefined;
  if (url.hostname === 'youtu.be') {
    id = url.pathname.split('/')[1];
  } else if (HOSTS.has(url.hostname)) {
    const [first, second] = url.pathname.split('/').slice(1);
    id =
      first === 'watch' ? url.searchParams.get('v') : ['embed', 'shorts', 'live'].includes(first ?? '') ? second : null;
  }
  return id && YOUTUBE_ID.test(id) ? id : undefined;
}
