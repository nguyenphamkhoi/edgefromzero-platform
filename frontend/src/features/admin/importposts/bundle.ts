import type { Bundle, ImportPostRequest, SeriesFile } from './types';

/** The Import bundle read from the picked folder: `bundle.json` and the image files under `posts/<slug>/`. */
export interface LoadedBundle {
  bundle: Bundle;
  /** The image files of one post, named as `bundle.json` names them; a missing file is left out (the server refuses). */
  imagesOf: (post: ImportPostRequest) => File[];
}

/** Why a picked folder is not an Import bundle. */
export class BundleReadError extends Error {}

/** The path of a picked file below the picked folder (`webkitRelativePath` starts with the folder's own name). */
function pathInBundle(file: File): string {
  const relative = file.webkitRelativePath || file.name;
  const slash = relative.indexOf('/');
  return slash < 0 ? relative : relative.slice(slash + 1);
}

function isString(value: unknown): value is string {
  return typeof value === 'string';
}

function isSeriesFile(value: unknown): value is SeriesFile {
  const v = value as Partial<SeriesFile> | null;
  return typeof v === 'object' && v !== null && isString(v.slug) && isString(v.yaml);
}

function isPost(value: unknown): value is ImportPostRequest {
  const v = value as Partial<ImportPostRequest> | null;
  return (
    typeof v === 'object' &&
    v !== null &&
    isString(v.slug) &&
    isString(v.frontmatter) &&
    isString(v.html) &&
    Array.isArray(v.images) &&
    v.images.every((i) => typeof i === 'object' && i !== null && isString(i.name) && isString(i.ref))
  );
}

/** Reads the folder the import script wrote; refuses a folder without a readable `bundle.json` of format version 1. */
export async function readBundle(files: readonly File[]): Promise<LoadedBundle> {
  const byPath = new Map(files.map((file) => [pathInBundle(file), file] as const));
  const manifest = byPath.get('bundle.json');
  if (!manifest) throw new BundleReadError('The folder has no bundle.json. Pick the folder the import script wrote.');
  let parsed: unknown;
  try {
    parsed = JSON.parse(await manifest.text());
  } catch {
    throw new BundleReadError('bundle.json is not valid JSON.');
  }
  const data = parsed as Partial<Bundle> | null;
  if (typeof data !== 'object' || data === null || data.formatVersion !== 1) {
    throw new BundleReadError('bundle.json is not an Import bundle of format version 1.');
  }
  if (!Array.isArray(data.series) || !data.series.every(isSeriesFile)) {
    throw new BundleReadError('bundle.json has no valid list of series.');
  }
  if (!Array.isArray(data.posts) || !data.posts.every(isPost)) {
    throw new BundleReadError('bundle.json has no valid list of posts.');
  }
  const bundle: Bundle = {
    formatVersion: 1,
    sourceCommit: isString(data.sourceCommit) ? data.sourceCommit : null,
    series: data.series,
    posts: data.posts,
  };
  return {
    bundle,
    imagesOf: (post) =>
      post.images.flatMap((image) => {
        const file = byPath.get(`posts/${post.slug}/${image.name}`);
        return file ? [file] : [];
      }),
  };
}
