// Fails the build when the entry chunk or the `public` route-group chunk reaches admin, journal or editor (TipTap) code
// through static imports. Reads dist/.vite/manifest.json; vite.config.ts puts that code into the manual chunks
// `admin`, `journal` and `editor`, so an import of one of them from the public side shows up in the manifest.
import { readFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const FORBIDDEN_CHUNK_NAMES = ['admin', 'journal', 'editor'];
const FORBIDDEN_SOURCES = [
  'src/features/admin',
  'src/features/journal',
  'src/shared/richtext/editor',
  '@tiptap/',
  'prosemirror-',
];
const PUBLIC_GROUP = 'src/app/groups/public.tsx';

function isForbidden(chunk) {
  if (chunk.name && FORBIDDEN_CHUNK_NAMES.includes(chunk.name)) return true;
  return [chunk.src, chunk.file].some((path) => path && FORBIDDEN_SOURCES.some((part) => path.includes(part)));
}

/** Returns one message per forbidden chunk reachable by static imports from the entry or the public group. */
export function findViolations(manifest) {
  const roots = Object.entries(manifest)
    .filter(([key, chunk]) => chunk.isEntry || key === PUBLIC_GROUP)
    .map(([key]) => key);
  const violations = [];
  for (const root of roots) {
    const seen = new Set();
    const stack = [[root, root]];
    while (stack.length > 0) {
      const [key, path] = stack.pop();
      if (seen.has(key)) continue;
      seen.add(key);
      const chunk = manifest[key];
      if (!chunk) continue;
      if (key !== root && isForbidden(chunk)) violations.push(`${root} imports ${key} (${path})`);
      for (const next of chunk.imports ?? []) stack.push([next, `${path} -> ${next}`]);
    }
  }
  return violations;
}

function main() {
  const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
  let manifest;
  try {
    manifest = JSON.parse(readFileSync(resolve(root, 'dist/.vite/manifest.json'), 'utf8'));
  } catch (error) {
    console.error(`check-bundles: cannot read dist/.vite/manifest.json (${error.message}); run vite build first`);
    process.exit(1);
  }
  if (!manifest[PUBLIC_GROUP]) {
    console.error(`check-bundles: the manifest has no chunk for ${PUBLIC_GROUP}`);
    process.exit(1);
  }
  const violations = findViolations(manifest);
  if (violations.length > 0) {
    console.error('check-bundles: the public side reaches admin, journal or editor code:');
    for (const violation of violations) console.error(`  ${violation}`);
    process.exit(1);
  }
  console.log('check-bundles: ok, the entry and the public chunk import no admin, journal or editor code');
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) main();
