/** A heading's video marker at its end: `[t=m:ss]` or `[t=h:mm:ss]` (the old blog's `parseTimestamp`). */
const MARKER = /\s*\[t=(\d{1,3}):(\d{2})(?::(\d{2}))?\]\s*$/;

export interface Timestamp {
  /** The heading text without the marker, trimmed. */
  text: string;
  /** The position in the video, or null without a valid marker. */
  seconds: number | null;
  /** The marker as people read it (`1:05`, `1:02:03`), or null. */
  label: string | null;
}

/**
 * Splits a heading's text into its words and the video position of a trailing marker. A marker with minutes or seconds
 * of 60 or more is not a position: it is removed from the text all the same and gives no link.
 */
export function parseTimestamp(raw: string): Timestamp {
  const match = MARKER.exec(raw);
  if (!match) return { text: raw.trim(), seconds: null, label: null };
  const text = raw.slice(0, match.index).trim();
  const [, first, second, third] = match;
  const hours = third === undefined ? 0 : Number(first);
  const minutes = third === undefined ? Number(first) : Number(second);
  const secs = third === undefined ? Number(second) : Number(third);
  if (secs >= 60 || (third !== undefined && minutes >= 60)) return { text, seconds: null, label: null };
  const label = third === undefined ? `${minutes}:${second}` : `${hours}:${second}:${third}`;
  return { text, seconds: hours * 3600 + minutes * 60 + secs, label };
}

/** The text with a trailing marker removed and nothing else changed (the last text of a rendered heading). */
export function stripMarker(text: string): string {
  return text.replace(MARKER, '');
}

/** The link of a timestamp: the video on YouTube at that second. */
export function timestampUrl(youtubeId: string, seconds: number): string {
  return `https://www.youtube.com/watch?v=${encodeURIComponent(youtubeId)}&t=${seconds}s`;
}

export interface TocEntry {
  level: 2 | 3;
  id: string;
  text: string;
  seconds: number | null;
  label: string | null;
}

/** Elements whose headings `RichTextView` never renders as headings, so they are left out of the count. */
const NOT_RENDERED =
  'pre, script, style, iframe, object, embed, svg, math, noscript, textarea, select, button, form, [data-youtube-id]';

function slugify(text: string): string {
  const slug = text
    .toLowerCase()
    .normalize('NFKD')
    .replace(/[̀-ͯ]/g, '')
    .replace(/[^a-z0-9\s-]/g, '')
    .trim()
    .replace(/[\s-]+/g, '-');
  return slug || 'section';
}

/**
 * The `h2` and `h3` of a body in document order (the order `RichTextView` renders them), each with a unique id: the
 * slug of its text, `-2`, `-3` … on a clash.
 */
export function buildToc(html: string): TocEntry[] {
  const body = new DOMParser().parseFromString(html, 'text/html').body;
  const used = new Map<string, number>();
  const taken = new Set<string>();
  return Array.from(body.querySelectorAll('h2, h3'))
    .filter((heading) => heading.parentElement?.closest(NOT_RENDERED) == null)
    .map((heading) => {
      const parsed = parseTimestamp(heading.textContent ?? '');
      const base = slugify(parsed.text);
      let count = used.get(base) ?? 0;
      let id = count === 0 ? base : `${base}-${count + 1}`;
      while (taken.has(id)) {
        count += 1;
        id = `${base}-${count + 1}`;
      }
      used.set(base, count + 1);
      taken.add(id);
      return { level: heading.tagName === 'H2' ? 2 : 3, id, ...parsed } as TocEntry;
    });
}
