/**
 * Quote blocks (FRM-04): `<blockquote data-quote="<handle>" data-quote-link="/forum/t/<n>/<slug>[#reply-<k>]">`, the
 * same rule as the server's FORUM policy. The server keeps a Quote block only when both values are valid and refuses one
 * holding more than 1 000 characters of text.
 */

/** The most text a Quote block holds, in characters. */
export const QUOTE_MAX = 1000;

/** A Handle: 3–20 of `[a-z0-9_]`. */
const QUOTE_HANDLE = /^[a-z0-9_]{3,20}$/;
/** A thread's address (Phase 2 decision 16) with an optional reply anchor; the slug is at most 80 characters. */
const QUOTE_LINK =
  /^\/forum\/t\/[1-9]\d{0,17}\/(?=[a-z0-9-]{1,80}(?:#|$))[a-z0-9]+(?:-[a-z0-9]+)*(?:#reply-[1-9]\d{0,8})?$/;

export interface QuoteSource {
  /** The quoted author's Handle. */
  handle: string;
  /** The quoted post's address. */
  link: string;
}

/** Whether a blockquote's attributes make a Quote block (both valid). */
export function isQuote(handle: string | null, link: string | null): boolean {
  return handle !== null && link !== null && QUOTE_HANDLE.test(handle) && QUOTE_LINK.test(link);
}

/**
 * The HTML of a Quote block holding `text` (cut to {@link QUOTE_MAX} characters, one paragraph per line) followed by an
 * empty paragraph to write on. Text is set as text, never parsed as HTML.
 */
export function quoteHtml(source: QuoteSource, text: string): string {
  const doc = document.implementation.createHTMLDocument('');
  const block = doc.createElement('blockquote');
  block.setAttribute('data-quote', source.handle);
  block.setAttribute('data-quote-link', source.link);
  const cut = Array.from(text.trim()).slice(0, QUOTE_MAX).join('');
  for (const line of cut.split(/\s*\n\s*/)) {
    if (line === '') continue;
    const paragraph = doc.createElement('p');
    paragraph.textContent = line;
    block.append(paragraph);
  }
  return `${block.outerHTML}<p></p>`;
}
