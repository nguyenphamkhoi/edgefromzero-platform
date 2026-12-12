#!/usr/bin/env node
// MIG-01 (ADR 0033, Phase 4 decision 6): builds the Import bundle from a built copy of the old site.
//
//   node scripts/import-blog/build-bundle.mjs <site-dir> <out-dir> [--git-dir <dir>]
//
// <site-dir> is the old repository with its built dist/ (scripts/import-blog.sh makes that copy). The bundle is
// <out-dir>/bundle.json and the image files under <out-dir>/posts/<slug>/. The script only collects: it reads each
// post's frontmatter text (between the first two --- lines), its built page dist/posts/<slug>/index.html, the image files
// of the post folder and every root-relative <img src> of the built page that is not under /_astro/ (from dist/), with
// their SHA-256; the series files content/series/*.yaml; and the commit of --git-dir (default <site-dir>). The server
// parses all of it. Node 22, no dependency.

import { createHash } from 'node:crypto';
import { execFileSync } from 'node:child_process';
import { copyFileSync, existsSync, mkdirSync, readdirSync, readFileSync, statSync, writeFileSync } from 'node:fs';
import { extname, join, relative, resolve, sep } from 'node:path';
import { fileURLToPath } from 'node:url';

export const FORMAT_VERSION = 1;
const IMAGE_EXTENSIONS = new Set(['.png', '.jpg', '.jpeg', '.gif', '.webp', '.avif', '.svg']);
const POST_FILES = ['index.mdx', 'index.md'];

/** A bundle problem that stops the run (exit 1). */
export class BundleError extends Error {}

/** The text between the first two `---` lines of an MDX file, or null when it has none. */
export function frontmatterOf(text) {
  const lines = text.replace(/^﻿/, '').split(/\r?\n/);
  if (lines[0]?.trim() !== '---') {
    return null;
  }
  const end = lines.findIndex((line, index) => index > 0 && line.trim() === '---');
  return end < 0 ? null : lines.slice(1, end).join('\n') + '\n';
}

/** True when the frontmatter text holds a `draft: true` line (the only key the script looks at). */
export function isDraft(frontmatter) {
  return /^draft:\s*true\s*(#.*)?$/m.test(frontmatter);
}

/** Every root-relative image address of a built page, not under /_astro/, without query or fragment, decoded. */
export function rootImagesOf(html) {
  const paths = new Set();
  for (const match of html.matchAll(/<img\b[^>]*?\ssrc\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))/gi)) {
    const raw = (match[1] ?? match[2] ?? match[3] ?? '').trim().replace(/&amp;/g, '&');
    if (!raw.startsWith('/') || raw.startsWith('//') || raw.startsWith('/_astro/')) {
      continue;
    }
    const path = raw.split(/[?#]/, 1)[0];
    try {
      paths.add(decodeURIComponent(path));
    } catch {
      paths.add(path);
    }
  }
  return [...paths];
}

function sha256(bytes) {
  return createHash('sha256').update(bytes).digest('hex');
}

/** A plain file name for the request: every run outside [A-Za-z0-9._-] becomes one -, unique within the post. */
function fileName(wanted, taken) {
  let name = wanted.replace(/[^A-Za-z0-9._-]+/g, '-').replace(/^[-.]+/, '') || 'image';
  if (taken.has(name)) {
    const extension = extname(name);
    const stem = name.slice(0, name.length - extension.length);
    let n = 2;
    while (taken.has(`${stem}-${n}${extension}`)) {
      n++;
    }
    name = `${stem}-${n}${extension}`;
  }
  taken.add(name);
  return name;
}

function imageFilesIn(folder) {
  const found = [];
  const walk = (dir) => {
    for (const entry of readdirSync(dir, { withFileTypes: true }).sort((a, b) => a.name.localeCompare(b.name))) {
      const path = join(dir, entry.name);
      if (entry.isDirectory()) {
        walk(path);
      } else if (entry.isFile() && IMAGE_EXTENSIONS.has(extname(entry.name).toLowerCase())) {
        found.push(path);
      }
    }
  };
  walk(folder);
  return found;
}

function sourceCommit(gitDir) {
  try {
    return execFileSync('git', ['-C', gitDir, 'rev-parse', 'HEAD'], {
      encoding: 'utf8',
      stdio: ['ignore', 'pipe', 'ignore'],
    }).trim();
  } catch {
    return null;
  }
}

/** The posts of content/posts: folders with an index.mdx (or index.md), and loose <slug>.mdx files. */
function postSources(postsDir) {
  const sources = [];
  for (const entry of readdirSync(postsDir, { withFileTypes: true }).sort((a, b) => a.name.localeCompare(b.name))) {
    if (entry.isDirectory()) {
      const file = POST_FILES.map((name) => join(postsDir, entry.name, name)).find((path) => existsSync(path));
      if (file) {
        sources.push({ slug: entry.name, file, folder: join(postsDir, entry.name) });
      }
    } else if (entry.isFile() && /\.mdx?$/.test(entry.name)) {
      sources.push({ slug: entry.name.replace(/\.mdx?$/, ''), file: join(postsDir, entry.name), folder: null });
    }
  }
  return sources;
}

/**
 * Builds the bundle; returns `{ posts, series, images, warnings }` counts and messages. Throws BundleError when a post
 * has no frontmatter or no built page (a draft without a built page is skipped with a warning).
 */
export function buildBundle(siteDir, outDir, { gitDir = siteDir } = {}) {
  const postsDir = join(siteDir, 'content', 'posts');
  const seriesDir = join(siteDir, 'content', 'series');
  const distDir = join(siteDir, 'dist');
  if (!existsSync(postsDir)) {
    throw new BundleError(`No content/posts folder in ${siteDir}.`);
  }
  if (!existsSync(distDir)) {
    throw new BundleError(`No dist/ in ${siteDir}: build the site first.`);
  }
  if (existsSync(outDir) && readdirSync(outDir).length > 0) {
    throw new BundleError(`${outDir} is not empty; give a new folder.`);
  }
  const warnings = [];
  const problems = [];
  const series = existsSync(seriesDir)
    ? readdirSync(seriesDir)
        .filter((name) => /\.ya?ml$/.test(name))
        .sort()
        .map((name) => ({
          slug: name.replace(/\.ya?ml$/, ''),
          yaml: readFileSync(join(seriesDir, name), 'utf8'),
        }))
    : [];
  const posts = [];
  const copies = [];
  for (const source of postSources(postsDir)) {
    const frontmatter = frontmatterOf(readFileSync(source.file, 'utf8'));
    if (frontmatter === null) {
      problems.push(`${relative(siteDir, source.file)} has no frontmatter between two --- lines.`);
      continue;
    }
    const page = join(distDir, 'posts', source.slug, 'index.html');
    if (!existsSync(page)) {
      if (isDraft(frontmatter)) {
        warnings.push(`Draft ${source.slug} has no built page and is not in the bundle.`);
      } else {
        problems.push(`Post ${source.slug} has no built page (dist/posts/${source.slug}/index.html).`);
      }
      continue;
    }
    const html = readFileSync(page, 'utf8');
    const taken = new Set();
    const images = [];
    const add = (path, ref, wanted) => {
      const bytes = readFileSync(path);
      const name = fileName(wanted, taken);
      images.push({ name, ref, sha256: sha256(bytes), bytes: bytes.length });
      copies.push({ from: path, to: join(outDir, 'posts', source.slug, name) });
    };
    if (source.folder) {
      for (const path of imageFilesIn(source.folder)) {
        const ref = relative(source.folder, path).split(sep).join('/');
        add(path, ref, ref);
      }
    }
    for (const path of rootImagesOf(html)) {
      const file = join(distDir, ...path.split('/').filter(Boolean));
      if (!existsSync(file) || !statSync(file).isFile()) {
        warnings.push(`Post ${source.slug}: image ${path} is not in dist/; the import will refuse the post.`);
        continue;
      }
      add(file, path, `root-${path.split('/').filter(Boolean).join('-')}`);
    }
    posts.push({ slug: source.slug, frontmatter, html, images });
  }
  if (problems.length > 0) {
    throw new BundleError(problems.join('\n'));
  }
  mkdirSync(outDir, { recursive: true });
  for (const copy of copies) {
    mkdirSync(join(copy.to, '..'), { recursive: true });
    copyFileSync(copy.from, copy.to);
  }
  const bundle = { formatVersion: FORMAT_VERSION, sourceCommit: sourceCommit(gitDir), series, posts };
  writeFileSync(join(outDir, 'bundle.json'), JSON.stringify(bundle, null, 2) + '\n');
  return { posts: posts.length, series: series.length, images: copies.length, warnings };
}

function main(argv) {
  const args = [...argv];
  let gitDir;
  const at = args.indexOf('--git-dir');
  if (at >= 0) {
    gitDir = args[at + 1];
    args.splice(at, 2);
  }
  if (args.length !== 2 || (at >= 0 && !gitDir)) {
    process.stderr.write('Usage: node build-bundle.mjs <site-dir> <out-dir> [--git-dir <dir>]\n');
    return 2;
  }
  try {
    const result = buildBundle(args[0], args[1], gitDir ? { gitDir } : {});
    for (const warning of result.warnings) {
      process.stderr.write(`warning: ${warning}\n`);
    }
    process.stdout.write(
      `Bundle written to ${args[1]}: ${result.posts} posts, ${result.series} series, ${result.images} images.\n`,
    );
    return 0;
  } catch (error) {
    if (error instanceof BundleError) {
      process.stderr.write(`${error.message}\n`);
      return 1;
    }
    throw error;
  }
}

if (process.argv[1] && fileURLToPath(import.meta.url) === resolve(process.argv[1])) {
  process.exitCode = main(process.argv.slice(2));
}

