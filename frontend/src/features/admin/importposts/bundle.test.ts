import { BundleReadError, readBundle } from './bundle';

function picked(path: string, content: string, type = 'application/octet-stream'): File {
  const file = new File([content], path.split('/').pop() ?? path, { type });
  Object.defineProperty(file, 'webkitRelativePath', { value: path });
  return file;
}

const manifest = {
  formatVersion: 1,
  sourceCommit: 'abc123',
  series: [{ slug: 'trading-basics', yaml: 'title: Trading basics\n' }],
  posts: [
    {
      slug: 'what-is-an-edge',
      frontmatter: 'title: What is an edge\n',
      html: '<article></article>',
      images: [
        { name: 'edge-curve.png', ref: './edge-curve.png', sha256: 'a'.repeat(64), bytes: 3 },
        { name: 'missing.png', ref: './missing.png', sha256: 'b'.repeat(64), bytes: 3 },
      ],
    },
  ],
};

describe('readBundle', () => {
  it('reads bundle.json and finds the image files of a post when the folder is an Import bundle', async () => {
    const loaded = await readBundle([
      picked('out/bundle.json', JSON.stringify(manifest)),
      picked('out/posts/what-is-an-edge/edge-curve.png', 'png'),
      picked('out/posts/other-post/edge-curve.png', 'other'),
    ]);

    expect(loaded.bundle.series).toHaveLength(1);
    expect(loaded.bundle.sourceCommit).toBe('abc123');
    const images = loaded.imagesOf(loaded.bundle.posts[0]!);
    expect(images).toHaveLength(1);
    expect(await images[0]!.text()).toBe('png');
  });

  it('refuses when the folder has no bundle.json', async () => {
    await expect(readBundle([picked('out/posts/a/b.png', 'x')])).rejects.toBeInstanceOf(BundleReadError);
  });

  it('refuses when bundle.json is not JSON or has another format version', async () => {
    await expect(readBundle([picked('out/bundle.json', '{')])).rejects.toThrow('not valid JSON');
    await expect(
      readBundle([picked('out/bundle.json', JSON.stringify({ ...manifest, formatVersion: 2 }))]),
    ).rejects.toThrow('format version 1');
  });

  it('refuses when a post lacks a field', async () => {
    const broken = { ...manifest, posts: [{ slug: 'x', html: '' }] };
    await expect(readBundle([picked('out/bundle.json', JSON.stringify(broken))])).rejects.toThrow('list of posts');
  });
});
