// MIG-01: the Import bundle builder and scripts/import-blog.sh over the fixture old site (node --test, no dependency).
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { cpSync, existsSync, mkdtempSync, readFileSync, readdirSync, rmSync, statSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { after, describe, it } from 'node:test';
import { fileURLToPath } from 'node:url';
import { BundleError, buildBundle, frontmatterOf, isDraft, rootImagesOf } from '../build-bundle.mjs';

const here = dirname(fileURLToPath(import.meta.url));
const fixture = join(here, 'fixture-site');
const script = join(here, '..', '..', 'import-blog.sh');
const temporary = [];

function tempDir() {
  const dir = mkdtempSync(join(tmpdir(), 'import-blog-test-'));
  temporary.push(dir);
  return dir;
}

function fixtureCopy() {
  const dir = tempDir();
  cpSync(fixture, dir, { recursive: true });
  return dir;
}

function listing(dir) {
  const files = [];
  const walk = (path) => {
    for (const entry of readdirSync(path, { withFileTypes: true })) {
      const child = join(path, entry.name);
      if (entry.isDirectory()) {
        walk(child);
      } else {
        files.push(`${child}:${statSync(child).size}`);
      }
    }
  };
  walk(dir);
  return files.sort();
}

after(() => {
  for (const dir of temporary) {
    rmSync(dir, { recursive: true, force: true });
  }
});

describe('frontmatterOf', () => {
  it('returns the text between the first two --- lines', () => {
    assert.equal(frontmatterOf('---\ntitle: A\nkind: article\n---\n\nBody\n---\n'), 'title: A\nkind: article\n');
    assert.equal(frontmatterOf('﻿---\r\ntitle: B\r\n---\r\n'), 'title: B\n');
  });

  it('returns null without a frontmatter block', () => {
    assert.equal(frontmatterOf('# Just markdown\n'), null);
    assert.equal(frontmatterOf('---\ntitle: never closed\n'), null);
  });
});

describe('isDraft', () => {
  it('reads only a draft: true line', () => {
    assert.equal(isDraft('title: A\ndraft: true\n'), true);
    assert.equal(isDraft('title: A\ndraft: false\n'), false);
    assert.equal(isDraft('title: "draft: true"\n'), false);
  });
});

describe('rootImagesOf', () => {
  it('keeps root-relative images outside /_astro/, decoded and without query', () => {
    const html =
      '<img src="/_astro/a.B1.webp"><img alt="x" src="/images/a%20b.png?v=1"><img src=\'/c.jpg#x\'>' +
      '<img src="https://example.com/d.png"><img src="//cdn.example.com/e.png"><img src=./f.png><img src=/g.png>';
    assert.deepEqual(rootImagesOf(html), ['/images/a b.png', '/c.jpg', '/g.png']);
  });
});

describe('buildBundle', () => {
  it('writes bundle.json and every original image of the fixture', () => {
    const out = join(tempDir(), 'bundle');
    const result = buildBundle(fixture, out);

    assert.deepEqual(
      { posts: result.posts, series: result.series, images: result.images },
      { posts: 6, series: 2, images: 5 },
    );
    const bundle = JSON.parse(readFileSync(join(out, 'bundle.json'), 'utf8'));
    assert.equal(bundle.formatVersion, 1);
    assert.ok(bundle.sourceCommit === null || /^[0-9a-f]{40}$/.test(bundle.sourceCommit));
    assert.deepEqual(
      bundle.series.map((series) => series.slug),
      ['python-tools', 'trading-basics'],
    );
    assert.match(bundle.series[1].yaml, /^title: Trading basics$/m);
    assert.deepEqual(
      bundle.posts.map((post) => post.slug),
      [
        'backtesting-without-lookahead',
        'draft-post-ideas',
        'fix-module-not-found',
        'sources-and-credits',
        'webp-only-screenshot',
        'what-is-an-edge',
      ],
    );
    const post = bundle.posts[0];
    assert.match(post.frontmatter, /^title: Backtesting without lookahead$/m);
    assert.ok(!post.frontmatter.includes('---'));
    assert.match(post.html, /data-language="python"/);
    assert.deepEqual(
      post.images.map((image) => [image.name, image.ref]),
      [
        ['chart.png', 'chart.png'],
        ['cover.jpg', 'cover.jpg'],
        ['root-images-shared-diagram.png', '/images/shared/diagram.png'],
      ],
    );
    for (const image of post.images) {
      const bytes = readFileSync(join(out, 'posts', post.slug, image.name));
      assert.equal(image.sha256, createHash('sha256').update(bytes).digest('hex'));
      assert.equal(image.bytes, bytes.length);
    }
    assert.ok(!existsSync(join(out, 'posts', post.slug, 'chart.Bx12abCd.webp')), 'no optimised /_astro/ copy');
    assert.deepEqual(
      bundle.posts[4].images.map((image) => image.name),
      ['screenshot.webp'],
    );
  });

  it('stops naming the post when a post folder has no built page', () => {
    const site = fixtureCopy();
    rmSync(join(site, 'dist', 'posts', 'fix-module-not-found'), { recursive: true });

    assert.throws(() => buildBundle(site, join(tempDir(), 'bundle')), (error) => {
      assert.ok(error instanceof BundleError);
      assert.match(error.message, /fix-module-not-found has no built page/);
      return true;
    });
  });

  it('skips a draft without a built page with a warning', () => {
    const site = fixtureCopy();
    rmSync(join(site, 'dist', 'posts', 'draft-post-ideas'), { recursive: true });

    const result = buildBundle(site, join(tempDir(), 'bundle'));
    assert.equal(result.posts, 5);
    assert.match(result.warnings.join('\n'), /Draft draft-post-ideas has no built page/);
  });

  it('refuses a folder that is not empty, a site without dist/ and a post without frontmatter', () => {
    const out = tempDir();
    writeFileSync(join(out, 'old.txt'), 'x');
    assert.throws(() => buildBundle(fixture, out), /not empty/);

    const noDist = fixtureCopy();
    rmSync(join(noDist, 'dist'), { recursive: true });
    assert.throws(() => buildBundle(noDist, join(tempDir(), 'b')), /No dist\//);

    const broken = fixtureCopy();
    writeFileSync(join(broken, 'content', 'posts', 'what-is-an-edge', 'index.mdx'), 'No frontmatter\n');
    assert.throws(() => buildBundle(broken, join(tempDir(), 'b')), /has no frontmatter/);
  });

  it('warns when a root-relative image is missing from dist/', () => {
    const site = fixtureCopy();
    rmSync(join(site, 'dist', 'images'), { recursive: true });

    const result = buildBundle(site, join(tempDir(), 'bundle'));
    assert.equal(result.images, 4);
    assert.match(result.warnings.join('\n'), /\/images\/shared\/diagram\.png is not in dist\//);
  });
});

describe('import-blog.sh', () => {
  it('builds the bundle from a copy with --skip-build and leaves the original untouched', () => {
    const before = listing(fixture);
    const out = join(tempDir(), 'bundle');
    const run = spawnSync('sh', [script, fixture, out, '--skip-build'], { encoding: 'utf8' });

    assert.equal(run.status, 0, run.stderr);
    assert.match(run.stdout, /6 posts, 2 series, 5 images/);
    assert.ok(existsSync(join(out, 'bundle.json')));
    assert.deepEqual(listing(fixture), before);
  });

  it('exits 1 when a post has no built page and 2 on a usage error', () => {
    const site = fixtureCopy();
    rmSync(join(site, 'dist', 'posts', 'what-is-an-edge'), { recursive: true });
    const missing = spawnSync('sh', [script, site, join(tempDir(), 'b'), '--skip-build'], { encoding: 'utf8' });
    assert.equal(missing.status, 1);
    assert.match(missing.stderr, /what-is-an-edge has no built page/);

    assert.equal(spawnSync('sh', [script, fixture], { encoding: 'utf8' }).status, 2);
    assert.equal(spawnSync('sh', [script, fixture, join(tempDir(), 'b'), '--fast'], { encoding: 'utf8' }).status, 2);
    const noDist = fixtureCopy();
    rmSync(join(noDist, 'dist'), { recursive: true });
    assert.equal(
      spawnSync('sh', [script, noDist, join(tempDir(), 'b'), '--skip-build'], { encoding: 'utf8' }).status,
      2,
    );
  });
});
