// Fixture sites for the whole-run tests of compare-urls: a small "old site" in the shape of the static blog's build
// (sitemap index, one child sitemap, RSS, pages with " — EdgeFromZero" titles and /_astro/ images) and a "new site" in
// the shape of the platform's answers (head tags of ADR 0034, " · EdgeFromZero", /media/ images, the sitemap 301s).
// Every page is a function of its fields, so a test changes one field of one page.

import { createServer } from 'node:http';

const OLD_HOST = 'https://edgefromzero.example';

/** One HTML page whose head carries the given fields; a null field leaves its tag out. */
export function html({ title, description, ogTitle, ogImage, canonical }) {
  const tags = [];
  if (title != null) tags.push(`<title>${title}</title>`);
  if (description != null) tags.push(`<meta name="description" content="${description}">`);
  if (ogTitle != null) tags.push(`<meta content="${ogTitle}" property="og:title" />`);
  if (ogImage != null) tags.push(`<meta property='og:image' content='${ogImage}'>`);
  if (canonical != null) tags.push(`<link rel="canonical" href="${canonical}">`);
  return (
    `<!doctype html><html lang="en"><head><meta charset="utf-8">${tags.join('')}</head>` +
    `<body><title>Not the head</title><div id="root"></div></body></html>`
  );
}

/** The pages both sites share: path, title, description. */
export const PAGES = [
  { path: '/', title: 'EdgeFromZero', description: 'Build a trading system from zero.' },
  { path: '/posts/', title: 'All posts', description: 'All posts on EdgeFromZero.' },
  { path: '/posts/risk-first/', title: 'Risk first', description: 'Size every position by the risk you accept.' },
  { path: '/series/start/', title: 'Start here', description: 'The first steps, in order.' },
  { path: '/topics/risk/', title: 'Topic: Risk', description: 'Posts about Risk.' },
  { path: '/about/', title: 'About', description: 'About' },
];

const page = (status, contentType, body, headers = {}) => ({
  status,
  headers: { 'content-type': contentType, ...headers },
  body,
});
const xml = (body) => page(200, 'application/xml', body);
const moved = (location) => ({ status: 301, headers: { location }, body: '' });

function documentTitle(title, separator) {
  return title === 'EdgeFromZero' ? title : `${title} ${separator} EdgeFromZero`;
}

/** The old site's routes; `changes` maps a path to fields that replace the page's. */
export function oldSite(changes = {}) {
  const routes = {
    '/sitemap-index.xml': xml(
      `<?xml version="1.0"?><sitemapindex xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">` +
        `<sitemap><loc>${OLD_HOST}/sitemap-0.xml</loc></sitemap></sitemapindex>`,
    ),
    '/sitemap-0.xml': xml(
      `<?xml version="1.0"?><urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">` +
        PAGES.map(({ path }) => `<url><loc>${OLD_HOST}${path}</loc></url>`).join('') +
        `</urlset>`,
    ),
    '/rss.xml': page(
      200,
      'application/rss+xml',
      `<?xml version="1.0"?><rss version="2.0"><channel><title>EdgeFromZero</title><link>${OLD_HOST}/</link>` +
        `<item><title>Risk first</title><link>${OLD_HOST}/posts/risk-first/</link></item>` +
        `<item><title>Journal</title><link><![CDATA[${OLD_HOST}/posts/journal/]]></link></item>` +
        `</channel></rss>`,
    ),
  };
  const all = [...PAGES, { path: '/posts/journal/', title: 'Journal every trade', description: 'Write it down.' }];
  for (const { path, title, description } of all) {
    const fields = {
      title: documentTitle(title, '—'),
      description,
      ogTitle: title,
      ogImage: `${OLD_HOST}/_astro/cover.webp`,
      canonical: `${OLD_HOST}${path}`,
      ...changes[path],
    };
    routes[path] = page(200, 'text/html', html(fields));
  }
  return routes;
}

/** The new site's routes; `changes` maps a path to fields that replace the page's, or to a whole route. */
export function newSite(base, changes = {}, routes = {}) {
  const site = {
    '/sitemap-index.xml': moved('/sitemap.xml'),
    '/sitemap-0.xml': moved('/sitemap.xml'),
    '/sitemap.xml': xml('<?xml version="1.0"?><urlset/>'),
    '/rss.xml': page(200, 'application/rss+xml; charset=utf-8', '<rss/>'),
    '/og-default.png': page(200, 'image/png', 'png'),
    '/media/content/2026/cover.png': page(200, 'image/png', 'png'),
    // The old /posts/journal/ moved here; one 301, same title and description.
    '/posts/journal/': moved('/posts/journal-every-trade/'),
  };
  const all = [
    ...PAGES,
    { path: '/posts/journal-every-trade/', title: 'Journal every trade', description: 'Write it down.' },
  ];
  for (const { path, title, description } of all) {
    const fields = {
      title: documentTitle(title, '·'),
      description: description.replace(' ', '  \n '),
      ogTitle: title,
      ogImage:
        path.startsWith('/posts/') && path !== '/posts/'
          ? `${base}/media/content/2026/cover.png`
          : `${base}/og-default.png`,
      canonical: `https://public.example${path}`,
      ...changes[path],
    };
    site[path] = page(200, 'text/html;charset=UTF-8', html(fields));
  }
  return { ...site, ...routes };
}

/** A route that answers a status without a body (a helper for tests). */
export const status = (code, headers = {}) => ({ status: code, headers, body: '' });

/**
 * Starts an HTTP server answering `routes(base)` (a function of its own base URL) on 127.0.0.1; the request log holds
 * `{ method, path, userAgent }` for every request. Resolves to `{ base, requests, close }`.
 */
export function serve(routesOf, createServerImpl = createServer, options = {}) {
  const requests = [];
  let routes = {};
  const server = createServerImpl(options, (request, response) => {
    const path = new URL(request.url, 'http://fixture.invalid').pathname;
    requests.push({ method: request.method, path, userAgent: request.headers['user-agent'] });
    const route = routes[path] ?? { status: 404, headers: { 'content-type': 'text/html' }, body: 'Not found' };
    response.writeHead(route.status, route.headers);
    response.end(request.method === 'HEAD' ? undefined : route.body);
  });
  return new Promise((resolve) => {
    server.listen(0, '127.0.0.1', () => {
      const scheme = options.cert ? 'https' : 'http';
      const base = `${scheme}://127.0.0.1:${server.address().port}`;
      routes = routesOf(base);
      resolve({ base, requests, close: () => new Promise((done) => server.close(done)) });
    });
  });
}
