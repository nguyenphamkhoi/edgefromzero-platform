// Whole runs of scripts/compare-urls.sh against two local fixture servers (MIG-03): the exit codes, the report and the
// rules that need the network (one 301 accepted, two refused, an expected redirect, the old site's broken pages).
import assert from 'node:assert/strict';
import { execFile, execFileSync } from 'node:child_process';
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { createServer as createHttpsServer } from 'node:https';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { after, before, describe, it } from 'node:test';
import { fileURLToPath } from 'node:url';
import { newSite, oldSite, serve, status } from './fixture-sites.mjs';

const SCRIPT = fileURLToPath(new URL('../../compare-urls.sh', import.meta.url));
const work = mkdtempSync(join(tmpdir(), 'compare-urls-'));

/** Runs the script; resolves to its exit code, stdout and stderr. */
function compareUrls(...args) {
  return new Promise((resolve) => {
    execFile('sh', [SCRIPT, ...args], { timeout: 60_000 }, (error, stdout, stderr) => {
      resolve({ code: error ? error.code : 0, stdout, stderr });
    });
  });
}

/** The report's table row of `path`. */
function row(report, path) {
  return report.split('\n').find((line) => line.includes(`| \`${path}\` |`));
}

const servers = [];
async function start(routesOf, createServerImpl, options) {
  const server = await serve(routesOf, createServerImpl, options);
  servers.push(server);
  return server;
}

after(async () => {
  await Promise.all(servers.map((server) => server.close()));
  rmSync(work, { recursive: true, force: true });
});

describe('compare-urls.sh', () => {
  let old;

  before(async () => {
    old = await start(() => oldSite());
  });

  it('exits 0 with every URL green and writes the report when the sites match', async () => {
    const fresh = await start((base) => newSite(base));
    const report = join(work, 'green.md');

    const result = await compareUrls(old.base, fresh.base, '--report', report);

    assert.equal(result.code, 0, result.stdout + result.stderr);
    assert.equal(readFileSync(report, 'utf8'), result.stdout);
    assert.match(result.stdout, /\*\*Summary:\*\* 10 URLs: 10 green, 0 with differences, 0 broken on the old site\./);
    for (const path of ['/', '/posts/', '/posts/risk-first/', '/series/start/', '/topics/risk/', '/about/']) {
      assert.match(row(result.stdout, path), /^\| green \|.*\| ok \(200\) \| ok \| ok \| ok \| ok \| ok \|$/, path);
    }
    assert.match(row(result.stdout, '/posts/journal/'), /ok \(301 to \/posts\/journal-every-trade\/\)/);
    assert.match(row(result.stdout, '/sitemap-index.xml'), /^\| green \|.*ok \(301 to \/sitemap.xml\)/);
    assert.match(row(result.stdout, '/sitemap-0.xml'), /^\| green \|/);
    assert.match(row(result.stdout, '/rss.xml'), /^\| green \|.*ok \(200\)/);
    assert.ok([...old.requests, ...fresh.requests].every((request) => request.userAgent === 'compare-urls'));
    assert.ok(fresh.requests.some((request) => request.path === '/media/content/2026/cover.png'));
  });

  it('exits 1 naming the URL and the field when one title changed', async () => {
    const changed = await start((base) =>
      newSite(base, { '/posts/risk-first/': { title: 'Risk second · EdgeFromZero' } }),
    );

    const result = await compareUrls(old.base, changed.base);

    assert.equal(result.code, 1);
    assert.match(
      row(result.stdout, '/posts/risk-first/'),
      /^\| DIFF \| `\/posts\/risk-first\/` \| ok \(200\) \| DIFF differs: old "Risk first — EdgeFromZero", new "Risk second · EdgeFromZero" \| ok \|/,
    );
    assert.match(result.stdout, /10 URLs: 9 green, 1 with differences/);
  });

  it('exits 1 when a page answers two redirects in a row', async () => {
    const chained = await start((base) =>
      newSite(
        base,
        {},
        {
          '/posts/journal/': status(301, { location: '/posts/hop/' }),
          '/posts/hop/': status(301, { location: '/posts/journal-every-trade/' }),
        },
      ),
    );

    const result = await compareUrls(old.base, chained.base);

    assert.equal(result.code, 1);
    assert.match(row(result.stdout, '/posts/journal/'), /DIFF 301 to \/posts\/hop\/, which answers a second redirect/);
  });

  it('exits 1 when a redirect leaves the compared host', async () => {
    const away = await start((base) =>
      newSite(base, {}, { '/posts/journal/': status(301, { location: 'https://elsewhere.example/posts/journal/' }) }),
    );

    const result = await compareUrls(old.base, away.base);

    assert.equal(result.code, 1);
    assert.match(row(result.stdout, '/posts/journal/'), /DIFF 301 off the compared host/);
  });

  it('accepts a 301 listed in the expected redirects file and refuses it without the file', async () => {
    const moved = await start((base) => newSite(base, {}, { '/topics/risk/': status(301, { location: '/posts/' }) }));
    const redirects = join(work, 'old-site-redirects.caddy');
    writeFileSync(redirects, '# MIG-02 shape\nredir /topics/risk/ /posts/ 301\n');

    const without = await compareUrls(old.base, moved.base);
    const listed = await compareUrls(old.base, moved.base, '--expected-redirects', redirects);

    assert.equal(without.code, 1);
    assert.match(row(without.stdout, '/topics/risk/'), /^\| DIFF \|.*ok \(301 to \/posts\/\) \| DIFF differs/);
    assert.equal(listed.code, 0, listed.stdout);
    assert.match(
      row(listed.stdout, '/topics/risk/'),
      /ok \(301 to \/posts\/, listed\) \| skipped \(expected redirect\)/,
    );
  });

  it('exits 1 and marks the row broken when the old site does not answer 200 for a listed page', async () => {
    const brokenOld = await start(() => ({ ...oldSite(), '/about/': status(404) }));
    const fresh = await start((base) => newSite(base));

    const result = await compareUrls(brokenOld.base, fresh.base);

    assert.equal(result.code, 1);
    assert.match(
      row(result.stdout, '/about/'),
      /^\| BROKEN \(old\) \| `\/about\/` \| DIFF the old site answers 404 \|/,
    );
    assert.match(result.stdout, /1 broken on the old site/);
  });

  it('reads /sitemap.xml when the old site has no sitemap index', async () => {
    const plainOld = await start(() => {
      const routes = oldSite();
      routes['/sitemap.xml'] = routes['/sitemap-0.xml'];
      delete routes['/sitemap-index.xml'];
      delete routes['/sitemap-0.xml'];
      return routes;
    });
    const fresh = await start((base) => newSite(base));

    const result = await compareUrls(plainOld.base, fresh.base);

    assert.equal(result.code, 0, result.stdout);
    assert.match(row(result.stdout, '/sitemap.xml'), /^\| green \|/);
    assert.equal(row(result.stdout, '/sitemap-index.xml'), undefined);
  });

  it('exits 2 when the old site cannot be read, the command line is wrong or the redirects file is invalid', async () => {
    const closed = await start(() => ({}));
    await closed.close();
    servers.splice(servers.indexOf(closed), 1);
    const invalid = join(work, 'invalid.caddy');
    writeFileSync(invalid, 'redir /a/ /b/ 302\n');

    const unreachable = await compareUrls(closed.base, 'https://localhost');
    const usage = await compareUrls(old.base);
    const badFile = await compareUrls(old.base, 'https://localhost', '--expected-redirects', invalid);
    const missingFile = await compareUrls(old.base, 'https://localhost', '--expected-redirects', join(work, 'none'));

    assert.equal(unreachable.code, 2);
    assert.match(unreachable.stderr, /cannot read the old site's URL list: ECONNREFUSED/);
    assert.equal(usage.code, 2);
    assert.match(usage.stderr, /Usage: compare-urls.sh <old-base> <new-base>/);
    assert.equal(badFile.code, 2);
    assert.match(badFile.stderr, /line 1/);
    assert.equal(missingFile.code, 2);
    assert.match(missingFile.stderr, /ENOENT/);
  });

  it('accepts a self-signed certificate only with --insecure', async (t) => {
    let key;
    let cert;
    try {
      execFileSync(
        'openssl',
        [
          'req',
          '-x509',
          '-newkey',
          'rsa:2048',
          '-nodes',
          '-days',
          '1',
          '-subj',
          '/CN=127.0.0.1',
          '-keyout',
          join(work, 'key.pem'),
          '-out',
          join(work, 'cert.pem'),
        ],
        { stdio: 'ignore' },
      );
      key = readFileSync(join(work, 'key.pem'));
      cert = readFileSync(join(work, 'cert.pem'));
    } catch {
      t.skip('openssl is not on this machine');
      return;
    }
    const secure = await start((base) => newSite(base), createHttpsServer, { key, cert });

    const strict = await compareUrls(old.base, secure.base);
    const insecure = await compareUrls(old.base, secure.base, '--insecure');

    assert.equal(strict.code, 1);
    assert.match(row(strict.stdout, '/posts/'), /DIFF new: /);
    assert.equal(insecure.code, 0, insecure.stdout);
  });
});
