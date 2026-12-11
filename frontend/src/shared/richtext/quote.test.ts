import { isQuote, QUOTE_MAX, quoteHtml } from './quote';

const SOURCE = { handle: 'ada', link: '/forum/t/7/position-sizing#reply-3' };

describe('quoteHtml', () => {
  it('builds a quote block with one paragraph per line and an empty paragraph after it when text is selected', () => {
    expect(quoteHtml(SOURCE, '  First line\n\nSecond line  ')).toBe(
      '<blockquote data-quote="ada" data-quote-link="/forum/t/7/position-sizing#reply-3">' +
        '<p>First line</p><p>Second line</p></blockquote><p></p>',
    );
  });

  it('sets markup in the selection as text when the selection holds tags', () => {
    expect(quoteHtml(SOURCE, '<script>alert(1)</script> & "x"')).toContain(
      '<p>&lt;script&gt;alert(1)&lt;/script&gt; &amp; "x"</p>',
    );
  });

  it('cuts the text to the limit when the selection is longer', () => {
    const html = quoteHtml(SOURCE, 'a'.repeat(QUOTE_MAX + 50));

    expect(html).toContain(`<p>${'a'.repeat(QUOTE_MAX)}</p>`);
    expect(html).not.toContain('a'.repeat(QUOTE_MAX + 1));
  });
});

describe('isQuote', () => {
  it('accepts a handle and a thread link with an optional reply anchor', () => {
    expect(isQuote('ada_1', '/forum/t/12/how-much')).toBe(true);
    expect(isQuote('ada_1', '/forum/t/12/how-much#reply-4')).toBe(true);
  });

  it('refuses other values when a field breaks the rule', () => {
    expect(isQuote(null, '/forum/t/12/x')).toBe(false);
    expect(isQuote('Ada', '/forum/t/12/x')).toBe(false);
    expect(isQuote('ada', 'https://evil.example/forum/t/12/x')).toBe(false);
    expect(isQuote('ada', 'javascript:alert(1)')).toBe(false);
    expect(isQuote('ada', `/forum/t/12/${'a'.repeat(81)}`)).toBe(false);
    expect(isQuote('ada', '/forum/t/12/x#reply-0')).toBe(false);
  });
});
