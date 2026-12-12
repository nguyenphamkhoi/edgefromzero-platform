import { IMAGE_MAX_BYTES, imageFileProblem, imagesWithoutAlt, mediaUrl, POST_IMAGE_SRC } from './images';

function file(type: string, size: number): File {
  const result = new File(['x'], 'a', { type });
  Object.defineProperty(result, 'size', { value: size });
  return result;
}

describe('images', () => {
  it('accepts a PNG or JPEG up to 10 MB when the file is checked', () => {
    expect(imageFileProblem(file('image/png', 10))).toBeUndefined();
    expect(imageFileProblem(file('image/jpeg', IMAGE_MAX_BYTES))).toBeUndefined();
  });

  it('names the problem when the file is another type or too large', () => {
    expect(imageFileProblem(file('image/gif', 10))).toBe('Only PNG and JPEG images can be uploaded.');
    expect(imageFileProblem(file('image/png', IMAGE_MAX_BYTES + 1))).toBe('That image is too large (at most 10 MB).');
  });

  it('counts the images without alt text when the body has some', () => {
    const html =
      '<p>a</p><img src="/media/content/2026/a.png"><img src="/media/content/2026/b.png" alt=" ">' +
      '<img src="/media/content/2026/c.png" alt="Chart">';
    expect(imagesWithoutAlt(html)).toBe(2);
    expect(imagesWithoutAlt('<p>No image</p>')).toBe(0);
  });

  it('maps a stored key to its public address when a cover is shown', () => {
    expect(mediaUrl('public/content/2026/a.png')).toBe('/media/content/2026/a.png');
    expect(POST_IMAGE_SRC.test('/media/content/2026/a.png')).toBe(true);
    expect(POST_IMAGE_SRC.test('/media/forum/2026/a.png')).toBe(false);
    expect(POST_IMAGE_SRC.test('https://example.com/a.png')).toBe(false);
  });
});
