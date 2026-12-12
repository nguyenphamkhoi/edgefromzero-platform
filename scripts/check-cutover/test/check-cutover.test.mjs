// Whole runs of scripts/check-cutover.sh (MIG-06) against local stand-ins: compare-urls' old site and a platform that
// plays Caddy after the switch (fixture-platform.mjs). Each run checks the exit code and the line of every check.
import assert from 'node:assert/strict';
import { execFile, execFileSync } from 'node:child_process';
import { existsSync, mkdtempSync, readFileSync, rmSync } from 'node:fs';
import { createServer as createHttpsServer } from 'node:https';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { after, before, describe, it } from 'node:test';
import { fileURLToPath } from 'node:url';
import { oldSite, serve } from '../../compare-urls/test/fixture-sites.mjs';
import { startPlatform } from './fixture-platform.mjs';

const SCRIPT = fileURLToPath(new URL('../../check-cutover.sh', import.meta.url));
const work = mkdtempSync(join(tmpdir(), 'check-cutover-'));

/** Runs the script with its reports in the test's folder; resolves to its exit code, stdout and stderr. */
function checkCutover(...args) {
  return new Promise((resolve) => {
    execFile(
      'sh',
      [SCRIPT, ...args],
      { timeout: 120_000, env: { ...process.env, TMPDIR: work } },
      (error, stdout, stderr) => {
        resolve({ code: error ? error.code : 0, stdout, stderr });
      },
    );
  });
}

/** The output line that contains `text`; fails when there is none. */
function line(stdout, text) {
  const found = stdout.split('\n').find((candidate) => candidate.includes(text));
  assert.ok(found, `no line with "${text}" in:\n${stdout}`);
  return found;
}

const servers = [];
async function platform(options) {
  const server = await startPlatform(options);
  servers.push(server);
  return server;
}

after(async () => {
  await Promise.all(servers.map((server) => server.close()));
  rmSync(work, { recursive: true, force: true });
});

describe('check-cutover.sh', () => {
  let old;

  before(async () => {
    old = await serve(() => oldSite());
    servers.push(old);
  });

  it('passes every check and keeps the comparison report when the switch is complete', async (t) => {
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
          '/CN=localhost',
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
    const apex = await platform({ createServerImpl: createHttpsServer, options: { key, cert } });

    const result = await checkCutover(apex.base, old.base, '--insecure');

    assert.equal(result.code, 0, result.stdout + result.stderr);
    const comparison = line(result.stdout, 'URL comparison');
    assert.match(comparison, /^ok {4}URL comparison: 10 URLs: 10 green, 0 with differences/);
    const report = comparison.match(/\(report (.+)\)$/)[1];
    assert.ok(existsSync(report));
    assert.match(readFileSync(report, 'utf8'), /\*\*Summary:\*\* 10 URLs: 10 green/);
    assert.match(
      line(result.stdout, '/rss.xml'),
      new RegExp(`^ok {4}/rss.xml is RSS 2.0 with 3 items, every link on ${apex.base}$`),
    );
    assert.match(
      line(result.stdout, '/posts/risk-first/:'),
      new RegExp(`^ok .*og:title "Risk first", og:image, canonical ${apex.base}/posts/risk-first/$`),
    );
    assert.match(line(result.stdout, '/posts/size-it/:'), /^ok .*og:title "Don't size by feel"/);
    assert.match(line(result.stdout, '/posts/journal-every-trade/:'), /^ok /);
    assert.equal(
      line(result.stdout, `www.localhost:${apex.port}`),
      `ok    https://www.localhost:${apex.port}/x?check=cutover answers 301 to https://localhost/x?check=cutover`,
    );
    assert.match(
      line(result.stdout, `beta.localhost:${apex.port}`),
      /^ok .* answers 301 to https:\/\/localhost\/x\?check=cutover$/,
    );
    assert.equal(
      line(result.stdout, '/robots.txt'),
      `ok    /robots.txt allows crawling and names ${apex.base}/sitemap.xml`,
    );
    assert.equal(line(result.stdout, '/ sends'), 'ok    / sends no X-Robots-Tag');
    assert.match(line(result.stdout, 'Launch check:'), /^Launch check: 0 failed/);
    assert.equal(line(result.stdout, 'launch check ('), 'ok    launch check (check-launch.sh --expect-indexing)');
    assert.match(result.stdout, /Cut-over check: 0 failed\n$/);
  });

  it('fails on each broken piece and names it, the other checks still passing', async () => {
    const apex = await platform({
      faults: {
        feedLinkOn: 'https://beta.example',
        canonicalOn: 'https://beta.example',
        noOgImage: true,
        betaHostServes: true,
        titleChange: true,
      },
    });

    const result = await checkCutover(apex.base, old.base);

    assert.equal(result.code, 1, result.stdout + result.stderr);
    assert.match(
      line(result.stdout, 'URL comparison'),
      /^FAIL {2}URL comparison: 10 URLs: 9 green, 1 with differences/,
    );
    assert.equal(
      line(result.stdout, '/rss.xml'),
      `FAIL  /rss.xml: 1 of 3 item links are not on ${apex.base}, first https://beta.example/posts/journal-every-trade/`,
    );
    assert.equal(
      line(result.stdout, '/posts/risk-first/:'),
      `FAIL  /posts/risk-first/: canonical https://beta.example/posts/risk-first/ not on ${apex.base}`,
    );
    assert.equal(line(result.stdout, '/posts/size-it/:'), 'FAIL  /posts/size-it/: no og:image');
    assert.doesNotMatch(result.stdout, /journal-every-trade\/:/);
    assert.match(line(result.stdout, `//www.localhost:${apex.port}`), /^ok /);
    assert.equal(
      line(result.stdout, `//beta.localhost:${apex.port}`),
      `FAIL  http://beta.localhost:${apex.port}/x?check=cutover answers 200, expected 301 to https://localhost/x?check=cutover`,
    );
    assert.match(line(result.stdout, '/robots.txt'), /^ok /);
    assert.match(line(result.stdout, 'launch check ('), /^ok /);
    assert.match(result.stdout, /Cut-over check: 5 failed\n$/);
  });

  it('fails while the site still runs as the beta', async () => {
    const apex = await platform({ faults: { beta: true } });

    const result = await checkCutover(apex.base, old.base);

    assert.equal(result.code, 1);
    assert.equal(
      line(result.stdout, '/robots.txt'),
      'FAIL  /robots.txt disallows everything (is SITE_BETA still true?)',
    );
    assert.equal(
      line(result.stdout, '/ sends'),
      'FAIL  / sends X-Robots-Tag: noindex, nofollow (is SITE_BETA still true?)',
    );
    assert.equal(
      line(result.stdout, '/posts/risk-first/:'),
      'FAIL  /posts/risk-first/: X-Robots-Tag: noindex, nofollow',
    );
    assert.match(line(result.stdout, 'launch check ('), /^FAIL {2}launch check .*see its lines above$/);
  });

  it('fails when the feed is not RSS 2.0 and when the old site cannot be reached', async () => {
    const apex = await platform({ faults: { notRss: true } });
    const closed = await serve(() => ({}));
    await closed.close();

    const result = await checkCutover(apex.base, closed.base);

    assert.equal(result.code, 1);
    assert.match(line(result.stdout, 'URL comparison'), /^FAIL {2}URL comparison could not run: /);
    assert.equal(line(result.stdout, '/rss.xml'), 'FAIL  /rss.xml is not RSS 2.0');
    assert.equal(
      line(result.stdout, 'no post page'),
      `FAIL  no post page to check (the feed has no link on ${apex.base})`,
    );
  });

  it('exits 2 on a usage error before any request', async () => {
    for (const args of [
      [],
      ['https://edgefromzero.example'],
      ['edgefromzero.example', 'https://old.example'],
      ['https://edgefromzero.example/posts', 'https://old.example'],
      ['https://edgefromzero.example', 'https://old.example', '--report'],
    ]) {
      const result = await checkCutover(...args);
      assert.equal(result.code, 2, args.join(' '));
      assert.match(result.stderr, /^Usage: check-cutover.sh <apex-base> <old-base> \[--insecure\]/);
      assert.equal(result.stdout, '');
    }
  });
});
