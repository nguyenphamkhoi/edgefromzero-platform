// Unit tests of the pure functions of compare-urls (MIG-03): node --test 'scripts/compare-urls/**/*.test.mjs'
import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import {
  collapse,
  compareHeads,
  createClient,
  decodeEntities,
  isGreen,
  normalizeTitle,
  parseArgs,
  parseExpectedRedirects,
  parseHead,
  parseRssLinks,
  parseSitemap,
  redirectDecision,
  renderCell,
  renderReport,
  summaryLine,
  UsageError,
} from '../compare-urls.mjs';

const OLD = 'https://old.example';
const NEW = 'https://localhost';
const IMAGE_OK = { status: 200, contentType: 'image/png' };

function head(overrides = {}) {
  return {
    title: 'Risk first · EdgeFromZero',
    description: 'Size every position.',
    ogTitle: 'Risk first',
    ogImage: '/og.png',
    canonical: 'https://any.example/posts/risk-first/',
    ...overrides,
  };
}

function compare(oldOverrides, newOverrides, options = {}) {
  return compareHeads(head(oldOverrides), head(newOverrides), {
    oldUrl: `${OLD}/posts/risk-first/`,
    newUrl: `${NEW}/posts/risk-first/`,
    image: IMAGE_OK,
    ...options,
  });
}

describe('parseArgs', () => {
  it('reads both bases and every option when all are given', () => {
    const options = parseArgs([
      'http://127.0.0.1:8080/',
      'https://localhost',
      '--insecure',
      '--report',
      '/tmp/r.md',
      '--expected-redirects',
      'redirects.caddy',
      '--site-name',
      'Edge',
    ]);
    assert.deepEqual(options, {
      insecure: true,
      report: '/tmp/r.md',
      expectedRedirects: 'redirects.caddy',
      siteName: 'Edge',
      oldBase: 'http://127.0.0.1:8080',
      newBase: 'https://localhost',
    });
  });

  it('defaults the site name to EdgeFromZero when no option is given', () => {
    const options = parseArgs([OLD, NEW]);
    assert.equal(options.siteName, 'EdgeFromZero');
    assert.equal(options.insecure, false);
    assert.equal(options.report, null);
  });

  it('refuses a wrong command line when a base is missing, extra, invalid or carries more than a host', () => {
    for (const argv of [
      [],
      [OLD],
      [OLD, NEW, 'https://third.example'],
      [OLD, 'ftp://x.example'],
      [OLD, 'not a url'],
      [OLD, 'https://user:secret@localhost'],
      [OLD, 'https://localhost/posts/'],
      [OLD, NEW, '--report'],
      [OLD, NEW, '--site-name', ' '],
      [OLD, NEW, '--follow'],
    ]) {
      assert.throws(() => parseArgs(argv), UsageError, argv.join(' '));
    }
  });
});

describe('parseExpectedRedirects', () => {
  it('reads redir lines and skips comments and blank lines when the file is MIG-02 shaped', () => {
    const redirects = parseExpectedRedirects(
      '# Reviewed redirects\n\nredir /series/ /posts/ 301\n  redir /old-post/ https://edgefromzero.com/posts/new/?a=1 301 # renamed\n' +
        'redir /x/ /y/ permanent\n',
    );
    assert.deepEqual(
      [...redirects],
      [
        ['/series/', '/posts/'],
        ['/old-post/', '/posts/new/?a=1'],
        ['/x/', '/y/'],
      ],
    );
  });

  it('refuses any other line when it is not a 301 redir', () => {
    for (const text of [
      'redir /a/ /b/',
      'redir /a/ /b/ 302',
      'redir a /b/ 301',
      'rewrite /a/ /b/',
      'redir /a/ /b/ 301 x',
    ]) {
      assert.throws(() => parseExpectedRedirects(text), UsageError, text);
    }
  });
});

describe('parseSitemap and parseRssLinks', () => {
  it('lists the child sitemaps of an index when the root is sitemapindex', () => {
    const parsed = parseSitemap(
      '<?xml version="1.0"?><sitemapindex><sitemap><loc> https://x.example/sitemap-0.xml </loc></sitemap></sitemapindex>',
    );
    assert.deepEqual(parsed, { isIndex: true, locs: ['https://x.example/sitemap-0.xml'] });
  });

  it('lists page locations with entities decoded when the root is urlset', () => {
    const parsed = parseSitemap(
      '<urlset><url><loc>https://x.example/a/?b=1&amp;c=2</loc></url><url><loc></loc></url></urlset>',
    );
    assert.deepEqual(parsed, { isIndex: false, locs: ['https://x.example/a/?b=1&c=2'] });
  });

  it('reads item links only, CDATA included, when the feed has a channel link', () => {
    const links = parseRssLinks(
      '<rss><channel><link>https://x.example/</link><item><link>https://x.example/posts/a/</link></item>' +
        '<item><title>B</title><link><![CDATA[https://x.example/posts/b/]]></link></item><item><title>none</title></item></channel></rss>',
    );
    assert.deepEqual(links, ['https://x.example/posts/a/', 'https://x.example/posts/b/']);
  });
});

describe('parseHead', () => {
  it('reads every field whatever the attribute order and quotes when they are in the head', () => {
    const fields = parseHead(
      `<html><head><title>
        Risk &amp; size &#x2014; Edge</title>
        <meta content="A &quot;quoted&quot; text" name="description">
        <meta property='og:title' content='Risk &#39;first&#39;'/>
        <meta property=og:image content=/og.png>
        <link href="https://x.example/a/" rel="alternate canonical">
      </head><body><meta name="description" content="body"></body></html>`,
    );
    assert.deepEqual(fields, {
      title: 'Risk & size — Edge',
      description: 'A "quoted" text',
      ogTitle: "Risk 'first'",
      ogImage: '/og.png',
      canonical: 'https://x.example/a/',
    });
  });

  it('gives null for every field when the head has none, and ignores tags after </head>', () => {
    assert.deepEqual(parseHead('<head></head><body><title>x</title><link rel="canonical" href="/x"></body>'), {
      title: null,
      description: null,
      ogTitle: null,
      ogImage: null,
      canonical: null,
    });
  });

  it('keeps the first of each when a field is repeated', () => {
    const fields = parseHead(
      '<head><meta name="description" content="one"><meta name="description" content="two"></head>',
    );
    assert.equal(fields.description, 'one');
  });

  it('does not take og:description or a property named description for the description', () => {
    const fields = parseHead(
      '<head><meta property="description" content="p"><meta property="og:description" content="o"></head>',
    );
    assert.equal(fields.description, null);
  });
});

describe('normalizeTitle', () => {
  it('removes a trailing separator and the site name when it is one of | · — – -', () => {
    for (const separator of ['|', '·', '—', '–', '-']) {
      assert.equal(normalizeTitle(`Risk first ${separator} EdgeFromZero`), 'Risk first', separator);
      assert.equal(normalizeTitle(`Risk first${separator}EdgeFromZero `), 'Risk first', separator);
    }
  });

  it('keeps the title when there is no suffix, another separator or the site name alone', () => {
    assert.equal(normalizeTitle('Risk first'), 'Risk first');
    assert.equal(normalizeTitle('Risk first : EdgeFromZero'), 'Risk first : EdgeFromZero');
    assert.equal(normalizeTitle('EdgeFromZero'), 'EdgeFromZero');
    assert.equal(normalizeTitle('EdgeFromZero - Risk first'), 'EdgeFromZero - Risk first');
    assert.equal(normalizeTitle(null), null);
  });

  it('removes the given site name when --site-name names another one', () => {
    assert.equal(normalizeTitle('Risk first | Edge (beta)', 'Edge (beta)'), 'Risk first');
    assert.equal(normalizeTitle('Risk first | EdgeFromZero', 'Edge (beta)'), 'Risk first | EdgeFromZero');
  });
});

describe('compareHeads', () => {
  it('passes every field when only the separator, white space, hosts and image URLs differ', () => {
    const checks = compare(
      { title: 'Risk first — EdgeFromZero', description: 'Size  every\n position.', ogImage: '/_astro/a.webp' },
      {
        title: 'Risk first · EdgeFromZero',
        ogImage: 'https://public.example/media/x.png',
        canonical: '/posts/risk-first/',
      },
    );
    assert.deepEqual(
      Object.values(checks).map((check) => check.ok),
      [true, true, true, true, true],
    );
  });

  it('reports the title and og:title when the text differs', () => {
    const checks = compare({}, { title: 'Risk second · EdgeFromZero', ogTitle: 'Risk second' });
    assert.equal(checks.title.ok, false);
    assert.equal(checks.title.old, 'Risk first · EdgeFromZero');
    assert.equal(checks.title.new, 'Risk second · EdgeFromZero');
    assert.equal(checks.ogTitle.ok, false);
  });

  it('reports the description when a word differs or one side has none', () => {
    assert.equal(compare({}, { description: 'Size every position!' }).description.ok, false);
    assert.equal(compare({}, { description: null }).description.ok, false);
    assert.equal(compare({ description: null }, { description: null }).description.ok, true);
  });

  it('reports og:image when it is missing on a side or the new one is not an image', () => {
    assert.match(compare({}, { ogImage: null }, { image: null }).ogImage.note, /missing/);
    assert.match(compare({ ogImage: null }, {}).ogImage.note, /missing on the old site/);
    assert.match(compare({}, {}, { image: { status: 404, contentType: 'text/html' } }).ogImage.note, /404 text\/html/);
    assert.match(compare({}, {}, { image: { status: 200, contentType: 'text/html' } }).ogImage.note, /200 text\/html/);
    assert.match(compare({}, {}, { image: { error: 'ECONNREFUSED' } }).ogImage.note, /ECONNREFUSED/);
  });

  it('reports the canonical when it is missing or its path is not the page path', () => {
    assert.match(compare({}, { canonical: null }).canonical.note, /missing on new/);
    assert.match(compare({ canonical: '' }, {}).canonical.note, /missing on old/);
    assert.match(
      compare({}, { canonical: 'https://localhost/posts/risk-first' }).canonical.note,
      /new path \/posts\/risk-first is not/,
    );
  });

  it('compares the new canonical with the redirect target when the page moved', () => {
    const checks = compareHeads(
      head({ canonical: '/posts/journal/' }),
      head({ canonical: '/posts/journal-every-trade/' }),
      {
        oldUrl: `${OLD}/posts/journal/`,
        newUrl: `${NEW}/posts/journal-every-trade/`,
        image: IMAGE_OK,
      },
    );
    assert.equal(checks.canonical.ok, true);
  });
});

describe('redirectDecision', () => {
  it('accepts a 301 to a path of the compared host when it is not listed', () => {
    assert.deepEqual(redirectDecision('/posts/a/', '/posts/b/', NEW), {
      ok: true,
      expected: false,
      url: `${NEW}/posts/b/`,
      path: '/posts/b/',
    });
    assert.equal(redirectDecision('/posts/a', 'b/', NEW).path, '/posts/b/');
  });

  it('refuses a 301 when it leaves the compared host or has no Location', () => {
    assert.match(redirectDecision('/a/', 'https://elsewhere.example/a/', NEW).note, /off the compared host/);
    assert.match(redirectDecision('/a/', 'http://localhost/a/', NEW).note, /off the compared host/);
    assert.match(redirectDecision('/a/', null, NEW).note, /without a Location/);
  });

  it('accepts a listed redirect only to its listed target', () => {
    const expected = new Map([['/series/', '/posts/']]);
    assert.equal(redirectDecision('/series/', `${NEW}/posts/`, NEW, expected).expected, true);
    assert.match(redirectDecision('/series/', '/topics/', NEW, expected).note, /expected redirect is \/posts\//);
  });
});

describe('report', () => {
  const green = { path: '/a/', broken: false, checks: { status: { ok: true, note: '200' }, title: { ok: true } } };
  const different = {
    path: '/b|c/',
    broken: false,
    checks: { status: { ok: true }, title: { ok: false, note: 'differs', old: 'A | B', new: 'A\nC' } },
  };
  const broken = { path: '/d/', broken: true, checks: { status: { ok: false, note: 'the old site answers 404' } } };

  it('writes one row per URL with escaped pipes and both values when a check differs', () => {
    const report = renderReport([green, different, broken], { oldBase: OLD, newBase: NEW });
    const rows = report.split('\n').filter((line) => line.startsWith('| ') && !line.startsWith('| Result'));
    assert.equal(rows.length, 3);
    assert.match(rows[0], /^\| green \| `\/a\/` \| ok \(200\) \| ok \| – \|/);
    assert.match(rows[1], /^\| DIFF \| `\/b\\\|c\/` \| ok \| DIFF differs: old "A \\\| B", new "A C" \|/);
    assert.match(rows[2], /^\| BROKEN \(old\) \| `\/d\/` \| DIFF the old site answers 404 \|/);
    assert.match(report, /\*\*Summary:\*\* 3 URLs: 1 green, 1 with differences, 1 broken on the old site\./);
  });

  it('marks skipped checks and cuts long values when a cell is rendered', () => {
    assert.equal(renderCell({ ok: true, skipped: true, note: 'expected redirect' }), 'skipped (expected redirect)');
    assert.equal(renderCell(undefined), '–');
    const long = renderCell({ ok: false, note: 'differs', old: 'x'.repeat(300), new: null });
    assert.match(long, /x{119}…", new \(none\)$/);
  });

  it('counts a row green only when nothing failed', () => {
    assert.equal(isGreen(green), true);
    assert.equal(isGreen(different), false);
    assert.equal(isGreen(broken), false);
    assert.equal(summaryLine([]), '**Summary:** 0 URLs: 0 green, 0 with differences, 0 broken on the old site.');
  });
});

describe('createClient', () => {
  it('sends at most four requests at once with its user agent and no redirect when many are queued', async () => {
    let active = 0;
    let peak = 0;
    const seen = [];
    const fetchImpl = async (url, init) => {
      seen.push(init);
      active++;
      peak = Math.max(peak, active);
      await new Promise((resolve) => setTimeout(resolve, 5));
      active--;
      return new Response('<html></html>', { status: 200, headers: { 'content-type': 'text/html' } });
    };
    const client = createClient({ fetchImpl });

    const answers = await Promise.all(Array.from({ length: 20 }, (_, i) => client.get(`https://x.example/${i}`)));

    assert.equal(answers.length, 20);
    assert.equal(peak, 4);
    assert.equal(client.maxActive, 4);
    assert.ok(seen.every((init) => init.redirect === 'manual' && init.headers['User-Agent'] === 'compare-urls'));
    assert.ok(seen.every((init) => /text\/html/.test(init.headers.Accept) && init.signal instanceof AbortSignal));
  });

  it('frees its slot when a request fails', async () => {
    let calls = 0;
    const client = createClient({
      limit: 1,
      fetchImpl: async () => {
        calls++;
        if (calls === 1) throw new TypeError('fetch failed');
        return new Response(null, { status: 204 });
      },
    });
    await assert.rejects(client.get('https://x.example/1'));
    assert.equal((await client.get('https://x.example/2')).status, 204);
  });
});

describe('small helpers', () => {
  it('decodes numeric and named references and keeps unknown ones', () => {
    assert.equal(decodeEntities('&#8212; &#x2019; &amp; &nbsp;&unknown; &#0;'), '— ’ &  &unknown; &#0;');
    assert.equal(collapse('  a \n\t b  '), 'a b');
    assert.equal(collapse(null), null);
  });
});
