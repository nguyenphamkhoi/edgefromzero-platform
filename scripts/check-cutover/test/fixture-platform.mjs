// A stand-in for the platform after the cut-over (MIG-06), for the tests of scripts/check-cutover.sh: the new site of
// compare-urls' fixtures (the old site's pages with the platform's head tags), plus the feed, robots.txt and the
// answers deploy/prod/test/check-launch.sh reads (security headers, hidden management endpoints, the login limit, the
// privacy page). With `edge: true` it also plays Caddy: the security headers of the Caddyfile on every answer and the
// REDIRECT_HOSTS block (www.<host> and beta.<host> answer 301 to https://<host><uri>). `faults` breaks one thing each.

import { readFileSync } from 'node:fs';
import { createServer } from 'node:http';
import { fileURLToPath } from 'node:url';
import { html, newSite } from '../../compare-urls/test/fixture-sites.mjs';

const CADDYFILE = fileURLToPath(new URL('../../../deploy/prod/Caddyfile', import.meta.url));

/** The Content-Security-Policy line of the Caddyfile, as check-launch.sh reads it. */
export function caddyCsp() {
  const match = readFileSync(CADDYFILE, 'utf8').match(/^\s*Content-Security-Policy "(.*)"\s*$/m);
  if (!match) throw new Error('no Content-Security-Policy line in the Caddyfile');
  return match[1];
}

const SHELL = '<!doctype html><html><head><title>EdgeFromZero</title></head><body><div id="root"></div></body></html>';
const page = (status, contentType, body, headers = {}) => ({
  status,
  headers: { 'content-type': contentType, ...headers },
  body,
});

/** The extra posts of the feed beyond compare-urls' new site. */
const FEED_POSTS = ['/posts/risk-first/', '/posts/journal-every-trade/', '/posts/size-it/'];

/**
 * The routes of the platform at `base` (its apex base URL, as APP_PUBLIC_URL). Faults: `feedLinkOn` (a host whose
 * base replaces the apex in the second feed link), `canonicalOn` (the same for the canonical of /posts/risk-first/),
 * `noOgImage` (on /posts/size-it/), `beta` (robots.txt disallows everything and every page sends X-Robots-Tag),
 * `titleChange` (the title of /about/ differs from the old site's), `notRss` (the feed is an Atom document).
 */
export function platformRoutes(base, faults = {}) {
  const canonicalOf = (path) => ({ canonical: `${base}${path}` });
  const changes = Object.fromEntries(
    [
      '/',
      '/posts/',
      '/posts/risk-first/',
      '/series/start/',
      '/topics/risk/',
      '/about/',
      '/posts/journal-every-trade/',
    ].map((path) => [path, canonicalOf(path)]),
  );
  if (faults.canonicalOn) {
    changes['/posts/risk-first/'] = { canonical: `${faults.canonicalOn}/posts/risk-first/` };
  }
  if (faults.titleChange) {
    changes['/about/'] = { ...changes['/about/'], title: 'About us · EdgeFromZero' };
  }
  const links = FEED_POSTS.map((path, i) => (i === 1 && faults.feedLinkOn ? faults.feedLinkOn : base) + path);
  const feed = faults.notRss
    ? '<?xml version="1.0"?><feed xmlns="http://www.w3.org/2005/Atom"><entry><link href="x"/></entry></feed>'
    : `<?xml version="1.0" encoding="UTF-8"?><rss version="2.0" xmlns:atom="http://www.w3.org/2005/Atom"><channel>` +
      `<title>EdgeFromZero</title><link>${base}/</link><atom:link href="${base}/rss.xml" rel="self"/>` +
      links.map((link) => `<item><title>A post</title><link>${link}</link><guid>${link}</guid></item>`).join('\n') +
      `</channel></rss>`;
  const robots = faults.beta
    ? 'User-agent: *\nDisallow: /\n'
    : `User-agent: *\nAllow: /\nDisallow: /api/\nDisallow: /preview\n\nSitemap: ${base}/sitemap.xml\n`;
  return newSite(base, changes, {
    '/rss.xml': page(200, 'application/rss+xml; charset=utf-8', feed),
    '/robots.txt': page(200, 'text/plain; charset=utf-8', robots),
    '/posts/size-it/': page(
      200,
      'text/html;charset=UTF-8',
      html({
        title: 'Size it · EdgeFromZero',
        description: 'Size every trade.',
        ogTitle: "Don't size by feel",
        ogImage: faults.noOgImage ? null : `${base}/og-default.png`,
        canonical: `${base}/posts/size-it/`,
      }),
    ),
    '/login': page(200, 'text/html', SHELL),
    '/api/v1/public/pages/privacy': page(200, 'application/json', '{"slug":"privacy","title":"Privacy policy"}'),
  });
}

/**
 * Starts the stand-in on 127.0.0.1 (HTTP, or HTTPS with `options.key` and `options.cert`); `faults` as in
 * `platformRoutes`, plus `betaHostServes` (beta.<host> answers the site instead of 301). Resolves to
 * `{ base, port, close }`; `base` is `<scheme>://localhost:<port>`.
 */
export function startPlatform({ edge = true, faults = {}, createServerImpl = createServer, options = {} } = {}) {
  const csp = caddyCsp();
  const failedLogins = new Map();
  let routes = {};
  let apexHost = '';
  const server = createServerImpl(options, (request, response) => {
    const url = new URL(request.url, 'http://fixture.invalid');
    const host = (request.headers.host ?? '').replace(/:\d+$/, '');
    const headers = {};
    if (edge) {
      Object.assign(headers, {
        'strict-transport-security': 'max-age=31536000',
        'x-content-type-options': 'nosniff',
        'referrer-policy': 'strict-origin-when-cross-origin',
        'content-security-policy': csp,
      });
      if (faults.beta) headers['x-robots-tag'] = 'noindex, nofollow';
    }
    let route;
    const redirectHost = host === `www.${apexHost}` || (host === `beta.${apexHost}` && !faults.betaHostServes);
    if (edge && redirectHost) {
      route = { status: 301, headers: { location: `https://${apexHost}${request.url}` }, body: '' };
    } else if (url.pathname === '/api/v1/auth/login' && request.method === 'POST') {
      route = login(request, failedLogins);
    } else if (url.pathname === '/preview') {
      route = page(200, 'text/html', SHELL, { 'x-robots-tag': 'noindex' });
    } else {
      route = routes[url.pathname] ?? page(200, 'text/html', SHELL);
    }
    response.writeHead(route.status, { ...headers, ...route.headers });
    response.end(request.method === 'HEAD' ? undefined : route.body);
  });
  return new Promise((resolve) => {
    server.listen(0, '127.0.0.1', () => {
      const { port } = server.address();
      const scheme = options.cert ? 'https' : 'http';
      const base = `${scheme}://localhost:${port}`;
      apexHost = 'localhost';
      routes = platformRoutes(base, faults);
      resolve({ base, port, close: () => new Promise((done) => server.close(done)) });
    });
  });
}

/** Five failed logins per address answer 401, the sixth 429 with Retry-After (the platform's limit). */
function login(request, failedLogins) {
  const count = (failedLogins.get(request.socket.remoteAddress) ?? 0) + 1;
  failedLogins.set(request.socket.remoteAddress, count);
  return count > 5
    ? page(429, 'application/problem+json', '{"code":"RATE_LIMITED"}', { 'retry-after': '900' })
    : page(401, 'application/problem+json', '{"code":"INVALID_CREDENTIALS"}');
}
