// MIG-03 URL comparison (Phase 4 decision 15): proves, URL by URL, that the new site answers every address of the old
// site's sitemap and feed with the same page. Node 22, built-in fetch, no dependency. Parsing and comparing are pure
// functions (exported for `node --test`); only `run` and `createClient` touch the network or the file system.
//
// Usage: sh scripts/compare-urls.sh <old-base> <new-base> [--insecure] [--report <file>]
//        [--expected-redirects <file>] [--site-name <name>]
// Exit: 0 every URL green, 1 a difference or a URL broken on the old site, 2 a usage or network error before the
// comparison.

import { readFile, writeFile } from 'node:fs/promises';
import { pathToFileURL } from 'node:url';

export const USER_AGENT = 'compare-urls';
export const TIMEOUT_MS = 20_000;
export const MAX_CONCURRENT = 4;
export const DEFAULT_SITE_NAME = 'EdgeFromZero';
export const EXIT = Object.freeze({ GREEN: 0, DIFFERENCE: 1, ERROR: 2 });

const USAGE =
  'Usage: compare-urls.sh <old-base> <new-base> [--insecure] [--report <file>] ' +
  '[--expected-redirects <file>] [--site-name <name>]';
const ACCEPT = 'text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8';
const MAX_CELL = 120;
const FIELDS = ['title', 'description', 'ogTitle', 'ogImage', 'canonical'];

/** A wrong command line or option file: exit 2 with the usage line. */
export class UsageError extends Error {}

// ---------------------------------------------------------------------------------------------------------------------
// Command line

/** The options of `argv` (without `node` and the script); throws UsageError. */
export function parseArgs(argv) {
  const options = { insecure: false, report: null, expectedRedirects: null, siteName: DEFAULT_SITE_NAME };
  const positional = [];
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === '--insecure') {
      options.insecure = true;
    } else if (arg === '--report' || arg === '--expected-redirects' || arg === '--site-name') {
      const value = argv[++i];
      if (value === undefined || value.trim() === '') {
        throw new UsageError(`${arg} needs a value`);
      }
      if (arg === '--report') options.report = value;
      else if (arg === '--expected-redirects') options.expectedRedirects = value;
      else options.siteName = value;
    } else if (arg.startsWith('-')) {
      throw new UsageError(`Unknown option ${arg}`);
    } else {
      positional.push(arg);
    }
  }
  if (positional.length !== 2) {
    throw new UsageError('Give the old and the new base URL');
  }
  options.oldBase = parseBase(positional[0]);
  options.newBase = parseBase(positional[1]);
  return options;
}

/** The origin of a base URL: http or https, no credentials, no path, query or fragment. */
export function parseBase(value) {
  let url;
  try {
    url = new URL(value);
  } catch {
    throw new UsageError(`Not a URL: ${value}`);
  }
  if (url.protocol !== 'http:' && url.protocol !== 'https:') {
    throw new UsageError(`Not an http or https URL: ${value}`);
  }
  if (url.username || url.password) {
    throw new UsageError('A base URL carries no credentials');
  }
  if (url.pathname !== '/' || url.search || url.hash) {
    throw new UsageError(`A base URL is a scheme and a host only: ${value}`);
  }
  return url.origin;
}

/**
 * The listed redirects of MIG-02's file (`redir <from> <to> 301`, one per line, `#` comments): a Map from the old path
 * to the target path (with its query). Any other non-blank line is a UsageError, so a typo cannot hide a redirect.
 */
export function parseExpectedRedirects(text) {
  const redirects = new Map();
  text.split(/\r?\n/).forEach((raw, index) => {
    const line = raw.replace(/(^|\s)#.*$/, '').trim();
    if (line === '') return;
    const tokens = line.split(/\s+/);
    const [directive, from, to, code] = tokens;
    if (directive !== 'redir' || tokens.length !== 4 || !from.startsWith('/') || !['301', 'permanent'].includes(code)) {
      throw new UsageError(`Expected redirects, line ${index + 1}: not "redir <from> <to> 301": ${raw.trim()}`);
    }
    const target = new URL(to, 'http://target.invalid');
    redirects.set(from, target.pathname + target.search);
  });
  return redirects;
}

// ---------------------------------------------------------------------------------------------------------------------
// Parsing (regular expressions over the head and the XML only, decision 15)

const NAMED_ENTITIES = { amp: '&', lt: '<', gt: '>', quot: '"', apos: "'", nbsp: '\u00a0' };

/** `text` with the XML/HTML character references of NAMED_ENTITIES and numeric ones decoded. */
export function decodeEntities(text) {
  return text.replace(/&(#x[0-9a-f]+|#[0-9]+|[a-z]+);/gi, (match, name) => {
    if (name[0] === '#') {
      const code = name[1] === 'x' || name[1] === 'X' ? parseInt(name.slice(2), 16) : parseInt(name.slice(1), 10);
      return code > 0 && code <= 0x10ffff ? String.fromCodePoint(code) : match;
    }
    return NAMED_ENTITIES[name.toLowerCase()] ?? match;
  });
}

/** Every run of white space as one space, trimmed; null stays null. */
export function collapse(text) {
  return text == null ? null : text.replace(/\s+/g, ' ').trim();
}

function xmlText(raw) {
  const cdata = raw.match(/^\s*<!\[CDATA\[([\s\S]*?)\]\]>\s*$/);
  return (cdata ? cdata[1] : decodeEntities(raw)).trim();
}

/** A sitemap or a sitemap index: whether it is an index, and its `<loc>` values. */
export function parseSitemap(xml) {
  return {
    isIndex: /<sitemapindex[\s>]/i.test(xml),
    locs: [...xml.matchAll(/<loc>([\s\S]*?)<\/loc>/gi)].map((match) => xmlText(match[1])).filter(Boolean),
  };
}

/** The `<link>` of every `<item>` of an RSS feed (the channel's own link is not an item). */
export function parseRssLinks(xml) {
  return [...xml.matchAll(/<item\b[\s\S]*?<\/item>/gi)]
    .map((item) => item[0].match(/<link>([\s\S]*?)<\/link>/i))
    .filter(Boolean)
    .map((match) => xmlText(match[1]))
    .filter(Boolean);
}

/** The path of `url` read against `base` (a sitemap's absolute URL names the old production host: it is ignored). */
export function pathOf(url, base) {
  return new URL(url, base).pathname;
}

/** The attributes of one start tag, lower-case names, decoded values. */
export function parseAttributes(tag) {
  const attributes = {};
  const body = tag.replace(/^<[a-z]+/i, '').replace(/\/?>$/, '');
  for (const match of body.matchAll(/([^\s=/>]+)(?:\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+)))?/g)) {
    const name = match[1].toLowerCase();
    if (!(name in attributes)) {
      attributes[name] = decodeEntities(match[2] ?? match[3] ?? match[4] ?? '');
    }
  }
  return attributes;
}

/**
 * The compared fields of a page's `<head>` (everything before the first `</head>`): title, meta description,
 * `og:title`, `og:image` and the canonical link's href, decoded; null when absent. The first of each counts.
 */
export function parseHead(html) {
  const end = html.search(/<\/head\s*>/i);
  const head = end < 0 ? html : html.slice(0, end);
  const fields = { title: null, description: null, ogTitle: null, ogImage: null, canonical: null };
  const title = head.match(/<title\b[^>]*>([\s\S]*?)<\/title\s*>/i);
  if (title) fields.title = collapse(decodeEntities(title[1]));
  for (const [tag] of head.matchAll(/<meta\b[^>]*>/gi)) {
    const attributes = parseAttributes(tag);
    const key = (attributes.property ?? attributes.name ?? '').toLowerCase();
    const content = attributes.content ?? null;
    if (key === 'description' && attributes.name !== undefined && fields.description === null) {
      fields.description = content;
    } else if (key === 'og:title' && fields.ogTitle === null) {
      fields.ogTitle = content;
    } else if (key === 'og:image' && fields.ogImage === null) {
      fields.ogImage = content;
    }
  }
  for (const [tag] of head.matchAll(/<link\b[^>]*>/gi)) {
    const attributes = parseAttributes(tag);
    const rel = (attributes.rel ?? '').toLowerCase().split(/\s+/);
    if (rel.includes('canonical') && fields.canonical === null) {
      fields.canonical = attributes.href ?? '';
    }
  }
  return fields;
}

// ---------------------------------------------------------------------------------------------------------------------
// Comparing

const ok = (note) => (note ? { ok: true, note } : { ok: true });
const skipped = (note) => ({ ok: true, skipped: true, note });
/** A failed check; the two values are shown beside the reason when given. */
const differs = (note, ...values) =>
  values.length === 0 ? { ok: false, note } : { ok: false, note, old: values[0], new: values[1] };

function escapeRegExp(text) {
  return text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

/**
 * A title for comparison: white space collapsed, then one trailing separator (`|`, `·`, `—`, `–`, `-`) followed by the
 * site name removed. A title that is the site name alone stays as it is.
 */
export function normalizeTitle(title, siteName = DEFAULT_SITE_NAME) {
  if (title == null) return null;
  const suffix = new RegExp(`\\s*[|·—–-]\\s*${escapeRegExp(collapse(siteName))}$`, 'iu');
  return collapse(title).replace(suffix, '').trim();
}

/**
 * The field checks of one page (decision 15), pure:
 * - `title`, `ogTitle`: equal after normalizeTitle (both absent is equal);
 * - `description`: equal after collapsing white space (both absent is equal);
 * - `ogImage`: present on both, and `image` (the new image's answer) is 200 with an `image/*` type;
 * - `canonical`: present on both, its path equal to the page's own path on each side (hosts ignored).
 *
 * @param pages.oldUrl the old page's URL; pages.newUrl the URL that answered 200 on the new site (a redirect target)
 * @param image `{ status, contentType }` or `{ error }` for the new og:image, null when the new page has none
 */
export function compareHeads(oldHead, newHead, { oldUrl, newUrl, siteName = DEFAULT_SITE_NAME, image = null }) {
  const checks = {};
  for (const field of ['title', 'ogTitle']) {
    const same = normalizeTitle(oldHead[field], siteName) === normalizeTitle(newHead[field], siteName);
    checks[field] = same ? ok() : differs('differs', oldHead[field], newHead[field]);
  }
  checks.description =
    collapse(oldHead.description) === collapse(newHead.description)
      ? ok()
      : differs('differs', oldHead.description, newHead.description);

  if (oldHead.ogImage == null || newHead.ogImage == null) {
    checks.ogImage = differs(
      oldHead.ogImage == null ? 'missing on the old site' : 'missing',
      oldHead.ogImage,
      newHead.ogImage,
    );
  } else if (image == null || image.error) {
    checks.ogImage = differs(`new image: ${image?.error ?? 'not requested'}`, oldHead.ogImage, newHead.ogImage);
  } else if (image.status !== 200 || !/^image\//i.test(image.contentType ?? '')) {
    checks.ogImage = differs(
      `new image answers ${image.status} ${image.contentType || 'without a type'}`,
      oldHead.ogImage,
      newHead.ogImage,
    );
  } else {
    checks.ogImage = ok();
  }

  checks.canonical = canonicalCheck(oldHead.canonical, oldUrl, newHead.canonical, newUrl);
  return checks;
}

function canonicalCheck(oldHref, oldUrl, newHref, newUrl) {
  const problems = [];
  for (const [side, href, pageUrl] of [
    ['old', oldHref, oldUrl],
    ['new', newHref, newUrl],
  ]) {
    if (href == null || href === '') {
      problems.push(`missing on ${side}`);
      continue;
    }
    let path;
    try {
      path = pathOf(href, pageUrl);
    } catch {
      problems.push(`${side} not a URL`);
      continue;
    }
    const own = new URL(pageUrl).pathname;
    if (path !== own) problems.push(`${side} path ${path} is not ${own}`);
  }
  return problems.length === 0 ? ok() : differs(problems.join('; '), oldHref, newHref);
}

/**
 * What a `301` from the new site's `fromPath` leads to, pure: refused without a Location or off the compared host;
 * a path listed in `expected` must go exactly to its listed target (then `expected: true`); else the target to check.
 */
export function redirectDecision(fromPath, location, newBase, expected = new Map()) {
  if (!location) {
    return { ok: false, note: '301 without a Location' };
  }
  let target;
  try {
    target = new URL(location, new URL(fromPath, newBase));
  } catch {
    return { ok: false, note: `301 to an invalid Location: ${location}` };
  }
  if (target.origin !== new URL(newBase).origin) {
    return { ok: false, note: `301 off the compared host: ${target.href}` };
  }
  const path = target.pathname + target.search;
  if (expected.has(fromPath)) {
    const listed = expected.get(fromPath);
    return listed === path
      ? { ok: true, expected: true, url: target.href, path }
      : { ok: false, note: `301 to ${path}, the expected redirect is ${listed}` };
  }
  return { ok: true, expected: false, url: target.href, path };
}

/** Whether every check of a row passed. */
export function isGreen(row) {
  return !row.broken && Object.values(row.checks).every((check) => check.ok);
}

// ---------------------------------------------------------------------------------------------------------------------
// Report

function cellValue(value) {
  if (value == null) return '(none)';
  const text = collapse(String(value));
  const cut = text.length > MAX_CELL ? `${text.slice(0, MAX_CELL - 1)}…` : text;
  return `"${cut}"`;
}

function escapeCell(text) {
  return text
    .replace(/\\/g, '\\\\')
    .replace(/\|/g, '\\|')
    .replace(/[\r\n]+/g, ' ');
}

/** One cell: `ok`, `–` for a check that does not apply, or `DIFF` with the reason and both values. */
export function renderCell(check) {
  if (check == null) return '–';
  if (check.skipped) return escapeCell(`skipped (${check.note})`);
  if (check.ok) return escapeCell(check.note ? `ok (${check.note})` : 'ok');
  const values = 'old' in check ? `: old ${cellValue(check.old)}, new ${cellValue(check.new)}` : '';
  return escapeCell(`DIFF ${check.note}${values}`);
}

/** The Markdown report: a heading, one table row per URL, and the summary line with the counts. */
export function renderReport(rows, { oldBase, newBase }) {
  const lines = [
    '# URL comparison',
    '',
    `Old site: ${oldBase}. New site: ${newBase}.`,
    '',
    '| Result | Path | Status | Title | Description | og:title | og:image | Canonical |',
    '|---|---|---|---|---|---|---|---|',
  ];
  for (const row of rows) {
    const result = row.broken ? 'BROKEN (old)' : isGreen(row) ? 'green' : 'DIFF';
    const cells = [result, `\`${escapeCell(row.path)}\``, renderCell(row.checks.status)];
    for (const field of FIELDS) cells.push(renderCell(row.checks[field]));
    lines.push(`| ${cells.join(' | ')} |`);
  }
  lines.push('', summaryLine(rows), '');
  return lines.join('\n');
}

/** "N URLs: G green, D with differences, B broken on the old site." */
export function summaryLine(rows) {
  const broken = rows.filter((row) => row.broken).length;
  const green = rows.filter(isGreen).length;
  const different = rows.length - green - broken;
  return `**Summary:** ${rows.length} URLs: ${green} green, ${different} with differences, ${broken} broken on the old site.`;
}

// ---------------------------------------------------------------------------------------------------------------------
// Network

function errorText(error) {
  if (error?.name === 'TimeoutError') return `timed out after ${TIMEOUT_MS / 1000} s`;
  const cause = error?.cause;
  return cause?.code ?? cause?.message ?? error?.message ?? String(error);
}

/**
 * The HTTP client: at most `limit` requests at once, a timeout per request, `User-Agent: compare-urls`, no redirect
 * followed (each `301` is decided by the caller), no credentials, no cookies.
 */
export function createClient({ limit = MAX_CONCURRENT, timeoutMs = TIMEOUT_MS, fetchImpl = globalThis.fetch } = {}) {
  let active = 0;
  let maxActive = 0;
  const waiting = [];
  const acquire = () =>
    new Promise((resolve) => {
      if (active < limit) {
        active++;
        maxActive = Math.max(maxActive, active);
        resolve();
      } else {
        waiting.push(resolve);
      }
    });
  const release = () => {
    const next = waiting.shift();
    if (next) next();
    else active--;
  };
  async function request(url, readBody) {
    await acquire();
    try {
      const response = await fetchImpl(url, {
        redirect: 'manual',
        headers: { 'User-Agent': USER_AGENT, Accept: ACCEPT },
        signal: AbortSignal.timeout(timeoutMs),
      });
      let body = '';
      if (readBody) body = await response.text();
      else await response.body?.cancel();
      return {
        status: response.status,
        location: response.headers.get('location'),
        contentType: response.headers.get('content-type') ?? '',
        body,
      };
    } finally {
      release();
    }
  }
  return {
    get: (url) => request(url, true),
    peek: (url) => request(url, false),
    get maxActive() {
      return maxActive;
    },
  };
}

/**
 * The URLs to compare, from the old site: `/sitemap-index.xml` and each child sitemap it lists (or `/sitemap.xml`
 * without an index), plus every item link of `/rss.xml`, deduplicated by path. Throws when one of them cannot be read.
 */
export async function discoverUrls(oldBase, client) {
  const pages = new Set();
  const feeds = [];
  const read = async (path) => {
    const response = await client.get(new URL(path, oldBase).href);
    return response;
  };
  const addPages = (locs) => locs.forEach((loc) => pages.add(pathOf(loc, oldBase)));

  const index = await read('/sitemap-index.xml');
  if (index.status === 200) {
    feeds.push('/sitemap-index.xml');
    const parsed = parseSitemap(index.body);
    if (parsed.isIndex) {
      for (const loc of parsed.locs) {
        const childPath = pathOf(loc, oldBase);
        const child = await read(childPath);
        if (child.status !== 200) throw new Error(`the old ${childPath} answers ${child.status}`);
        feeds.push(childPath);
        addPages(parseSitemap(child.body).locs);
      }
    } else {
      addPages(parsed.locs);
    }
  } else {
    const plain = await read('/sitemap.xml');
    if (plain.status !== 200) {
      throw new Error(`the old /sitemap-index.xml answers ${index.status} and /sitemap.xml ${plain.status}`);
    }
    feeds.push('/sitemap.xml');
    addPages(parseSitemap(plain.body).locs);
  }
  const rss = await read('/rss.xml');
  if (rss.status !== 200) throw new Error(`the old /rss.xml answers ${rss.status}`);
  feeds.push('/rss.xml');
  addPages(parseRssLinks(rss.body));
  return { pages: [...pages].sort(), feeds };
}

/** A sitemap or the feed on the new site: 200 with an XML type; a sitemap may answer one 301 to such a URL. */
export async function checkFeed(path, { newBase, client }) {
  const row = { path, checks: {}, broken: false };
  const isXml = (response) => /xml/i.test(response.contentType);
  try {
    const first = await client.get(new URL(path, newBase).href);
    if (first.status === 200) {
      row.checks.status = isXml(first) ? ok('200') : differs(`200 with ${first.contentType || 'no type'}`);
    } else if (first.status === 301 && path !== '/rss.xml') {
      const decision = redirectDecision(path, first.location, newBase);
      if (!decision.ok) {
        row.checks.status = differs(decision.note);
      } else {
        const target = await client.get(decision.url);
        row.checks.status =
          target.status === 200 && isXml(target)
            ? ok(`301 to ${decision.path}`)
            : differs(`301 to ${decision.path}, which answers ${target.status} ${target.contentType}`);
      }
    } else {
      row.checks.status = differs(`answers ${first.status}`);
    }
  } catch (error) {
    row.checks.status = differs(`new: ${errorText(error)}`);
  }
  return row;
}

/** One page of the old sitemap or feed, compared with the new site's answer (decision 15). */
export async function checkPage(path, { oldBase, newBase, client, siteName, expected }) {
  const row = { path, checks: {}, broken: false };
  const oldUrl = new URL(path, oldBase).href;
  let old;
  try {
    old = await client.get(oldUrl);
  } catch (error) {
    row.broken = true;
    row.checks.status = differs(`old: ${errorText(error)}`);
    return row;
  }
  if (old.status !== 200) {
    row.broken = true;
    row.checks.status = differs(`the old site answers ${old.status}`);
    return row;
  }

  let page;
  let pageUrl = new URL(path, newBase).href;
  try {
    const first = await client.get(pageUrl);
    if (first.status === 301) {
      const decision = redirectDecision(path, first.location, newBase, expected);
      if (!decision.ok) {
        row.checks.status = differs(decision.note);
        return row;
      }
      const target = await client.get(decision.url);
      if (target.status !== 200) {
        const why = target.status >= 300 && target.status < 400 ? 'a second redirect' : String(target.status);
        row.checks.status = differs(`301 to ${decision.path}, which answers ${why}`);
        return row;
      }
      if (decision.expected) {
        row.checks.status = ok(`301 to ${decision.path}, listed`);
        for (const field of FIELDS) row.checks[field] = skipped('expected redirect');
        return row;
      }
      row.checks.status = ok(`301 to ${decision.path}`);
      page = target;
      pageUrl = decision.url;
    } else if (first.status === 200) {
      row.checks.status = ok('200');
      page = first;
    } else {
      row.checks.status = differs(`the new site answers ${first.status}`);
      return row;
    }
  } catch (error) {
    row.checks.status = differs(`new: ${errorText(error)}`);
    return row;
  }

  const oldHead = parseHead(old.body);
  const newHead = parseHead(page.body);
  const image = newHead.ogImage == null ? null : await checkImage(newHead.ogImage, pageUrl, newBase, client);
  Object.assign(row.checks, compareHeads(oldHead, newHead, { oldUrl, newUrl: pageUrl, siteName, image }));
  return row;
}

/**
 * The new page's og:image, requested by its path on the compared host (the tag may name the public host of
 * `APP_PUBLIC_URL`, the comparison never leaves the given base).
 */
async function checkImage(ogImage, pageUrl, newBase, client) {
  try {
    const resolved = new URL(ogImage, pageUrl);
    const response = await client.peek(new URL(resolved.pathname + resolved.search, newBase).href);
    return { status: response.status, contentType: response.contentType };
  } catch (error) {
    return { error: errorText(error) };
  }
}

// ---------------------------------------------------------------------------------------------------------------------
// Entry point

/** The whole run: returns the exit code; the report goes to `io.out` and to `--report`. */
export async function run(argv, io = { out: process.stdout, err: process.stderr }, fetchImpl = globalThis.fetch) {
  let options;
  let expected = new Map();
  try {
    options = parseArgs(argv);
    if (options.expectedRedirects) {
      let text;
      try {
        text = await readFile(options.expectedRedirects, 'utf8');
      } catch (error) {
        throw new UsageError(`Cannot read ${options.expectedRedirects}: ${error.code ?? error.message}`);
      }
      expected = parseExpectedRedirects(text);
    }
  } catch (error) {
    if (!(error instanceof UsageError)) throw error;
    io.err.write(`compare-urls: ${error.message}\n${USAGE}\n`);
    return EXIT.ERROR;
  }
  if (options.insecure) {
    // The local stack's self-signed certificate (the built-in fetch reads this setting).
    process.env.NODE_TLS_REJECT_UNAUTHORIZED = '0';
  }

  const client = createClient({ fetchImpl });
  let urls;
  try {
    urls = await discoverUrls(options.oldBase, client);
  } catch (error) {
    io.err.write(`compare-urls: cannot read the old site's URL list: ${errorText(error)}\n`);
    return EXIT.ERROR;
  }
  io.err.write(`compare-urls: ${urls.pages.length} pages and ${urls.feeds.length} feed URLs\n`);

  const context = { ...options, client, expected };
  const rows = await Promise.all([
    ...urls.feeds.map((path) => checkFeed(path, context)),
    ...urls.pages.map((path) => checkPage(path, context)),
  ]);
  const report = renderReport(rows, options);
  io.out.write(report);
  if (options.report) {
    try {
      await writeFile(options.report, report);
    } catch (error) {
      io.err.write(`compare-urls: cannot write ${options.report}: ${error.code ?? error.message}\n`);
      return EXIT.ERROR;
    }
  }
  return rows.every(isGreen) ? EXIT.GREEN : EXIT.DIFFERENCE;
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  process.exitCode = await run(process.argv.slice(2));
}
