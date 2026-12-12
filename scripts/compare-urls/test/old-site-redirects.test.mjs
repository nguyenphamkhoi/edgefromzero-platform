// MIG-02's reviewed redirect file (deploy/prod/old-site-redirects.caddy) and its two readers: compare-urls'
// --expected-redirects (the hand-over from MIG-03) and deploy/prod/test/check-old-paths.sh (its format rules, and a
// whole run against a local server that answers the way the Caddyfile does). Caddy itself is checked against the
// running stack (MIG-02 Result, MIG-05's e2e job).
import assert from 'node:assert/strict';
import { execFile } from 'node:child_process';
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { createServer } from 'node:http';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { after, describe, it } from 'node:test';
import { fileURLToPath } from 'node:url';
import { parseExpectedRedirects } from '../compare-urls.mjs';
import { newSite, oldSite, serve, status } from './fixture-sites.mjs';

const fromHere = (path) => fileURLToPath(new URL(path, import.meta.url));
const REDIRECT_FILE = fromHere('../../../deploy/prod/old-site-redirects.caddy');
const SAMPLE = fromHere('./old-site-redirects.sample.caddy');
const COMPARE = fromHere('../../compare-urls.sh');
const CHECK = fromHere('../../../deploy/prod/test/check-old-paths.sh');
const work = mkdtempSync(join(tmpdir(), 'old-site-redirects-'));

/** Runs a shell script; resolves to its exit code, stdout and stderr. */
function run(script, ...args) {
  return new Promise((resolve) => {
    execFile('sh', [script, ...args], { timeout: 60_000 }, (error, stdout, stderr) => {
      resolve({ code: error ? error.code : 0, stdout, stderr });
    });
  });
}

function file(name, text) {
  const path = join(work, name);
  writeFileSync(path, text);
  return path;
}

const servers = [];
after(async () => {
  await Promise.all(servers.map((server) => server.close()));
  rmSync(work, { recursive: true, force: true });
});

describe('the reviewed redirect file', () => {
  it('parses for compare-urls when it is the repository file or the sample', () => {
    assert.ok(parseExpectedRedirects(readFileSync(REDIRECT_FILE, 'utf8')) instanceof Map);
    assert.deepEqual(
      [...parseExpectedRedirects(readFileSync(SAMPLE, 'utf8'))],
      [
        ['/topics/risk/', '/posts/'],
        ['/posts/old-journal-post/', '/posts/journal/'],
        ['/gotchas/2/', '/gotchas/?page=2'],
      ],
    );
  });

  it('passes the format check of check-old-paths when it is the repository file or the sample', async () => {
    const repository = await run(CHECK, '--lint-only');
    const sample = await run(CHECK, '--lint-only', '--redirects', SAMPLE);

    assert.equal(repository.code, 0, repository.stderr);
    assert.match(repository.stdout, /old-site-redirects\.caddy is valid/);
    assert.equal(sample.code, 0, sample.stderr);
    assert.match(sample.stdout, /is valid \(3 redirects\)/);
  });

  it('fails the format check with the line named when a line breaks a rule', async () => {
    const cases = {
      'redir /a/ https://elsewhere.example/a/ 301': /<to> must be a path on this site/,
      'redir /a/ //elsewhere.example/a/ 301': /<to> must be a path on this site/,
      'redir /a/ posts/ 301': /<to> must be a path on this site, starting with \//,
      'redir /a/ /{path} 301': /<to> must be a path on this site/,
      'redir /a/* /posts/ 301': /<from> must be one exact path/,
      'redir /a/?x=1 /posts/ 301': /<from> must be one exact path/,
      'redir a/ /posts/ 301': /<from> must start with \//,
      'redir /a/ /posts/ 302': /not "redir <from> <to> 301"/,
      'redir /a/ /posts/': /not "redir <from> <to> 301"/,
      'rewrite /a/ /posts/ 301': /not "redir <from> <to> 301"/,
      'redir /a/ /posts/ 301\nredir /a/ /about/ 301': /line 3: \/a\/ is listed twice/,
    };
    for (const [line, message] of Object.entries(cases)) {
      const result = await run(CHECK, '--lint-only', '--redirects', file('bad.caddy', `# header\n${line}\n`));

      assert.equal(result.code, 1, line);
      assert.match(result.stderr, message, line);
      assert.match(result.stderr, /line \d/, line);
    }
  });
});

describe('compare-urls.sh --expected-redirects with the redirect file format', () => {
  it('accepts an old URL whose 301 target is the one the sample lists and refuses another target', async () => {
    const old = await serve(() => oldSite());
    const listed = await serve((base) => newSite(base, {}, { '/topics/risk/': status(301, { location: '/posts/' }) }));
    const elsewhere = await serve((base) =>
      newSite(base, {}, { '/topics/risk/': status(301, { location: '/about/' }) }),
    );
    servers.push(old, listed, elsewhere);

    const accepted = await run(COMPARE, old.base, listed.base, '--expected-redirects', SAMPLE);
    const refused = await run(COMPARE, old.base, elsewhere.base, '--expected-redirects', SAMPLE);
    const repositoryFile = await run(COMPARE, old.base, listed.base, '--expected-redirects', REDIRECT_FILE);

    assert.equal(accepted.code, 0, accepted.stdout + accepted.stderr);
    assert.match(accepted.stdout, /\| `\/topics\/risk\/` \|.*ok \(301 to \/posts\/, listed\)/);
    assert.equal(refused.code, 1);
    assert.match(refused.stdout, /\| `\/topics\/risk\/` \|.*the expected redirect is \/posts\//);
    // The repository file holds no line yet (W18 fills it), so the same 301 is a difference there.
    assert.equal(repositoryFile.code, 1);
  });
});

/**
 * Answers the way deploy/prod/Caddyfile does for the paths check-old-paths.sh requests (the app's /sitemap-index.xml
 * 301 is absolute, as APP_PUBLIC_URL makes it), plus the lines of `listed`; `override` replaces the answer of one path
 * (with its query) by `{status, location}`.
 */
function caddyLike(listed = {}, override = {}) {
  return new Promise((resolve) => {
    const server = createServer((request, response) => {
      const url = new URL(request.url, 'http://fixture.invalid');
      const key = url.pathname + url.search;
      const answer = override[key] ?? listed[url.pathname] ?? rules(url, base);
      response.writeHead(answer.status, answer.location ? { location: answer.location } : {});
      response.end(answer.body ?? '');
    });
    let base;
    server.listen(0, '127.0.0.1', () => {
      base = `http://127.0.0.1:${server.address().port}`;
      const handle = { base, close: () => new Promise((done) => server.close(done)) };
      servers.push(handle);
      resolve(handle);
    });
  });
}

function rules(url, base) {
  const path = url.pathname;
  const moved = (location) => ({ status: 301, location });
  if (path.startsWith('/pagefind/')) return { status: 410 };
  if (/^\/sitemap-[0-9]+\.xml$/.test(path)) return moved('/sitemap.xml');
  if (path === '/sitemap-index.xml') return moved(`${base}/sitemap.xml`);
  if (/^\/(series|topics)(\/|\/index\.html)?$/.test(path)) return moved('/posts/');
  const page = /^\/posts\/([0-9]+)(\/|\/index\.html)?$/.exec(path);
  if (page) return moved(`/posts/?page=${page[1]}`);
  const index = /^(.*\/)index\.html$/.exec(path);
  if (index) return moved(index[1] + url.search);
  if (/^\/(posts|about|series\/[^/]+|topics\/[^/]+|posts\/[^/]+)$/.test(path)) return moved(`${path}/${url.search}`);
  return { status: 200, body: 'page' };
}

describe('check-old-paths.sh against a server', () => {
  it('exits 0 and counts every row and listed line when every old path answers as the Caddyfile says', async () => {
    const site = await caddyLike({
      '/topics/risk/': { status: 301, location: '/posts/' },
      '/posts/old-journal-post/': { status: 301, location: '/posts/journal/' },
      '/gotchas/2/': { status: 301, location: '/gotchas/?page=2' },
    });

    const result = await run(CHECK, site.base, '--redirects', SAMPLE);

    assert.equal(result.code, 0, result.stdout + result.stderr);
    assert.match(result.stdout, /ok {3}\/pagefind\/pagefind\.js → 410/);
    assert.match(result.stdout, /ok {3}\/sitemap-index\.xml → 301 \/sitemap\.xml/);
    assert.match(
      result.stdout,
      /ok {3}\/posts\/an-old-post\/index\.html\?ref=old → 301 \/posts\/an-old-post\/\?ref=old/,
    );
    assert.match(result.stdout, /ok {3}\/gotchas\/2\/ → 301 \/gotchas\/\?page=2/);
    assert.match(result.stdout, /27 old paths as expected .* \(3 from /);
  });

  it('exits 1 at the first difference with the path named when a row answers otherwise', async () => {
    const cases = [
      [{ '/pagefind/pagefind.js': { status: 404 } }, /\/pagefind\/pagefind\.js: expected 410, got 404/],
      [{ '/pagefind/pagefind.js': { status: 410, body: 'gone' } }, /expected an empty body with 410, got 4 bytes/],
      [
        { '/posts/2/': { status: 301, location: '/posts/2' } },
        /\/posts\/2\/: expected 301 to \/posts\/\?page=2, got 301 to \/posts\/2$/m,
      ],
      [
        { '/series/': { status: 302, location: '/posts/' } },
        /\/series\/: expected 301 to \/posts\/, got 302 to \/posts\//,
      ],
      [
        { '/sitemap-index.xml': { status: 301, location: 'https://elsewhere.example/sitemap.xml' } },
        /got 301 to https:\/\/elsewhere\.example\/sitemap\.xml/,
      ],
      [{ '/rss.xml': { status: 404 } }, /\/rss\.xml: expected 200, got 404/],
      [
        { '/sitemap.xml': { status: 301, location: '/sitemap-index.xml' } },
        /\/sitemap-0\.xml: its target \/sitemap\.xml answers 301 to \/sitemap-index\.xml, not 200 \(one hop\)/,
      ],
    ];
    for (const [override, message] of cases) {
      const site = await caddyLike({}, override);

      const result = await run(CHECK, site.base, '--redirects', REDIRECT_FILE);

      assert.equal(result.code, 1, JSON.stringify(override));
      assert.match(result.stderr, message, JSON.stringify(override));
    }
  });

  it('exits 1 naming the line when a listed redirect is not served', async () => {
    const site = await caddyLike();

    const result = await run(CHECK, site.base, '--redirects', SAMPLE);

    assert.equal(result.code, 1);
    assert.match(result.stderr, /\/topics\/risk\/: expected 301 to \/posts\/, got 200/);
  });

  it('exits 2 on a usage error or an unreadable file and 1 on an invalid file before any request', async () => {
    const site = await caddyLike();

    const noBase = await run(CHECK);
    const withPath = await run(CHECK, `${site.base}/posts/`);
    const missing = await run(CHECK, site.base, '--redirects', join(work, 'none'));
    const invalid = await run(
      CHECK,
      site.base,
      '--redirects',
      file('host.caddy', 'redir /a/ https://x.example/ 301\n'),
    );

    assert.equal(noBase.code, 2);
    assert.match(noBase.stderr, /Usage: check-old-paths\.sh <base>/);
    assert.equal(withPath.code, 2);
    assert.equal(missing.code, 2);
    assert.match(missing.stderr, /cannot read/);
    assert.equal(invalid.code, 1);
    assert.doesNotMatch(invalid.stdout, /ok /);
  });
});
