import { findViolations } from './check-bundles.mjs';

type Chunk = { file: string; name?: string; src?: string; isEntry?: boolean; imports?: string[] };

const clean: Record<string, Chunk> = {
  'index.html': { file: 'assets/index.js', isEntry: true, imports: ['_vendor.js'] },
  '_vendor.js': { file: 'assets/vendor.js', name: 'vendor' },
  'src/app/groups/public.tsx': {
    file: 'assets/public.js',
    name: 'public',
    src: 'src/app/groups/public.tsx',
    imports: ['_vendor.js'],
  },
  '_admin.js': { file: 'assets/admin.js', name: 'admin' },
};

describe('check-bundles', () => {
  it('reports nothing when the public side imports no admin code', () => {
    expect(findViolations(clean)).toEqual([]);
  });

  it('reports the planted violation when the public chunk imports the admin chunk', () => {
    const planted = {
      ...clean,
      'src/app/groups/public.tsx': { ...clean['src/app/groups/public.tsx']!, imports: ['_vendor.js', '_admin.js'] },
    };

    expect(findViolations(planted)).toEqual([expect.stringContaining('_admin.js')]);
  });

  it('reports a tiptap chunk reached through another chunk from the entry', () => {
    const planted = {
      ...clean,
      '_vendor.js': { file: 'assets/vendor.js', name: 'vendor', imports: ['_editor.js'] },
      '_editor.js': { file: 'assets/editor.js', name: 'editor' },
    };

    expect(findViolations(planted).length).toBeGreaterThan(0);
  });

  it('reports the rich-text editor source when the public chunk imports it', () => {
    const planted = {
      ...clean,
      'src/app/groups/public.tsx': { ...clean['src/app/groups/public.tsx']!, imports: ['_vendor.js', '_rte.js'] },
      '_rte.js': { file: 'assets/rte.js', src: 'src/shared/richtext/editor/RichTextEditor.tsx' },
    };

    expect(findViolations(planted)).toEqual([expect.stringContaining('_rte.js')]);
  });
});
