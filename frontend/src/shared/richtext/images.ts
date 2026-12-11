/** CMS-07: the rules an uploaded image meets before it is sent, and the alt-text check of a stored body. */

export const IMAGE_TYPES = ['image/png', 'image/jpeg'] as const;
export const IMAGE_MAX_BYTES = 10 * 1024 * 1024;
export const IMAGE_ALT_MAX = 200;

/** The public address of a post image: `/media/content/<yyyy>/<uuid>.png|jpg` (the only images a post may hold). */
export const POST_IMAGE_SRC = /^\/media\/content(\/[a-z0-9-]+)+\.(png|jpg)$/;

/** Why a file cannot be uploaded (type, then size), or `undefined` when it may be sent. */
export function imageFileProblem(file: File): string | undefined {
  if (!(IMAGE_TYPES as readonly string[]).includes(file.type)) return 'Only PNG and JPEG images can be uploaded.';
  if (file.size > IMAGE_MAX_BYTES) return 'That image is too large (at most 10 MB).';
  return undefined;
}

/** How many `<img>` of `html` have no alt text, or only blanks. */
export function imagesWithoutAlt(html: string): number {
  if (!/<img/i.test(html)) return 0;
  const doc = new DOMParser().parseFromString(html, 'text/html');
  return Array.from(doc.querySelectorAll('img')).filter((img) => (img.getAttribute('alt') ?? '').trim() === '').length;
}

/** The public address of a stored key: `public/content/2026/a.png` → `/media/content/2026/a.png`. */
export function mediaUrl(key: string): string {
  return `/media/${key.replace(/^public\//, '')}`;
}
