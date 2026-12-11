import { Editor } from '@tiptap/core';
import { editorExtensions, type EditorVariant } from './extensions';

const editors: Editor[] = [];

function html(content: string, variant: EditorVariant = 'post'): string {
  const editor = new Editor({ extensions: editorExtensions(variant), content });
  editors.push(editor);
  return editor.getHTML();
}

afterEach(() => {
  editors.splice(0).forEach((editor) => editor.destroy());
});

/** Every tag of ADR 0009's allowlist. */
const ALLOWED = new Set(
  'p h2 h3 h4 strong em u s ul ol li blockquote code pre br hr table thead tbody tr th td a img div'.split(' '),
);

function tagsOf(output: string): string[] {
  const body = new DOMParser().parseFromString(output, 'text/html').body;
  return Array.from(body.querySelectorAll('*')).map((element) => element.tagName.toLowerCase());
}

describe('editorExtensions', () => {
  it('keeps the YouTube placeholder empty with its id when the content holds one', () => {
    expect(html('<div data-youtube-id="dQw4w9WgXcQ"></div>')).toBe('<div data-youtube-id="dQw4w9WgXcQ"></div>');
  });

  it('drops a YouTube placeholder when its id is not 11 valid characters', () => {
    expect(html('<div data-youtube-id="x&quot;onerror"></div>')).not.toContain('data-youtube-id');
  });

  it('keeps a callout of a known kind and drops the wrapper of an unknown one', () => {
    expect(html('<div data-callout="tip"><p>Hint</p></div>')).toBe('<div data-callout="tip"><p>Hint</p></div>');
    expect(html('<div data-callout="danger"><p>Plain</p></div>')).toBe('<p>Plain</p>');
  });

  it('writes links without target, rel or class and drops a javascript: link', () => {
    expect(html('<p><a href="https://example.com" target="_blank">ok</a></p>')).toBe(
      '<p><a href="https://example.com">ok</a></p>',
    );
    expect(html('<p><a href="javascript:alert(1)">bad</a></p>')).toBe('<p>bad</p>');
  });

  it('writes a code block as pre and code with the language class', () => {
    expect(html('<pre><code class="language-python">x = 1</code></pre>')).toBe(
      '<pre><code class="language-python">x = 1</code></pre>',
    );
  });

  it('produces only allowlisted tags when the post holds every kind of block', () => {
    const output = html(
      '<h2>a</h2><h3>b</h3><h4>c</h4><p><strong>s</strong><em>e</em><u>u</u><s>x</s><code>c</code><br>' +
        '<a href="mailto:a@example.com">m</a></p><ul><li><p>1</p></li></ul><ol><li><p>2</p></li></ol>' +
        '<blockquote><p>q</p></blockquote><hr><pre><code>p</code></pre>' +
        '<table><tbody><tr><th>h</th></tr><tr><td>d</td></tr></tbody></table>' +
        '<img src="/media/content/a.png" alt="A"><div data-callout="note"><p>n</p></div>' +
        '<div data-youtube-id="dQw4w9WgXcQ"></div>',
    );

    const outside = tagsOf(output).filter((tag) => !ALLOWED.has(tag));
    // TipTap's table writes colgroup/col for column widths; the server's sanitizer removes them.
    expect(outside.filter((tag) => tag !== 'colgroup' && tag !== 'col')).toEqual([]);
    expect(output).toContain('<h4>c</h4>');
    expect(output).toContain('<th');
  });

  it('keeps post images and drops any other image when the variant is post', () => {
    const output = html(
      '<img src="/media/content/2026/a.png" alt="A"><img src="https://example.com/b.png" alt="B">' +
        '<img src="/media/forum/2026/c.png" alt="C">',
    );

    expect(output).toContain('src="/media/content/2026/a.png"');
    expect(output).not.toContain('example.com');
    expect(output).not.toContain('/media/forum/');
  });

  it('turns headings into paragraphs and drops YouTube and callouts when the variant is forum', () => {
    const output = html(
      '<h2>Title</h2><div data-callout="note"><p>n</p></div><div data-youtube-id="dQw4w9WgXcQ"></div>',
      'forum',
    );

    expect(output).toBe('<p>Title</p><p>n</p>');
  });

  it('keeps the quote block attributes when the variant is forum and drops them for posts', () => {
    const quote = '<blockquote data-quote="ada" data-quote-link="/forum/t/7/rules"><p>q</p></blockquote>';

    expect(html(quote, 'forum')).toBe(quote);
    expect(html(quote, 'post')).toBe('<blockquote><p>q</p></blockquote>');
  });
});
