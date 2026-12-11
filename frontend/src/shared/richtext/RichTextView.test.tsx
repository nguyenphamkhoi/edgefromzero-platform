import { render, screen } from '@testing-library/react';
import { RichTextView } from './RichTextView';

function view(html: string) {
  return render(<RichTextView html={html} />).container;
}

describe('RichTextView', () => {
  it('renders the allowed tags when the HTML holds headings, marks, lists and a table', () => {
    const container = view(
      '<h2>Setup</h2><p><strong>Bold</strong> <em>it</em> <u>u</u> <s>s</s> <code>x</code><br></p>' +
        '<ul><li>one</li></ul><ol><li>two</li></ol><blockquote><p>q</p></blockquote><hr>' +
        '<table><thead><tr><th>A</th></tr></thead><tbody><tr><td>1</td></tr></tbody></table>',
    );

    expect(screen.getByRole('heading', { level: 2, name: 'Setup' })).toBeInTheDocument();
    for (const tag of ['strong', 'em', 'u', 's', 'code', 'br', 'ul', 'ol', 'blockquote', 'hr', 'th', 'td']) {
      expect(container.querySelector(tag)).not.toBeNull();
    }
  });

  it('drops scripts, event attributes, iframes, svg and unsafe links when the HTML carries them', () => {
    const container = view(
      '<p onclick="alert(1)">text</p><script>alert(1)</script><iframe src="https://evil.example"></iframe>' +
        '<svg><script>alert(2)</script></svg><a href="javascript:alert(3)">bad</a><a href="https://ok.example">ok</a>' +
        '<img src="x" onerror="alert(4)"><img src="https://evil.example/a.png"><p style="color:red">styled</p>',
    );

    expect(container.querySelector('script, iframe, svg')).toBeNull();
    expect(container.querySelector('[onclick], [onerror], [style]')).toBeNull();
    expect(container.querySelectorAll('img')).toHaveLength(0);
    expect(screen.getByText('bad')).not.toHaveAttribute('href');
    expect(screen.getByText('ok')).toHaveAttribute('href', 'https://ok.example');
  });

  it('shows a mention as a link to the profile when the anchor carries data-mention', () => {
    view(
      '<p>Hi <a data-mention="" href="/members/ada_l" rel="noopener noreferrer nofollow ugc">@ada_l</a> ' +
        '<a href="/members/bob">@bob</a> <a data-mention="" href="/admin">@x</a></p>',
    );

    const mention = screen.getByRole('link', { name: '@ada_l' });
    expect(mention).toHaveAttribute('href', '/members/ada_l');
    expect(mention).toHaveAttribute('data-mention', '');
    expect(screen.getByText('@bob')).not.toHaveAttribute('href');
    expect(screen.getByText('@x')).not.toHaveAttribute('href');
  });

  it('keeps own images when their source is under /media/', () => {
    view('<img src="/media/content/a/b.png" alt="Chart">');

    expect(screen.getByAltText('Chart')).toHaveAttribute('src', '/media/content/a/b.png');
  });

  it('renders a YouTube placeholder as YouTubeLite without an iframe when the id is valid', () => {
    const container = view('<div data-youtube-id="dQw4w9WgXcQ"></div><div data-youtube-id="bad"></div>');

    expect(screen.getAllByRole('button', { name: /Play video/ })).toHaveLength(1);
    expect(container.querySelector('iframe')).toBeNull();
  });

  it('renders a labelled callout when the div names a known kind', () => {
    view('<div data-callout="warning"><p>Careful</p></div><div data-callout="danger"><p>Unwrapped</p></div>');

    expect(screen.getByRole('complementary', { name: 'Warning' })).toHaveTextContent('Careful');
    expect(screen.getByText('Unwrapped').closest('aside')).toBeNull();
  });

  it('renders a code block with a copy button when the HTML has pre and code', () => {
    view('<pre><code class="language-ts">const a = 1;</code></pre>');

    expect(screen.getByRole('button', { name: 'Copy ts code' })).toBeInTheDocument();
    expect(screen.getByText('const a = 1;')).toHaveClass('language-ts');
  });

  it('shows the author and a link when a blockquote is a valid quote block', () => {
    const container = view(
      '<blockquote data-quote="ada" data-quote-link="/forum/t/7/rules#reply-2"><p>Risk 1 %</p></blockquote>',
    );

    expect(screen.getByRole('link', { name: 'ada wrote:' })).toHaveAttribute('href', '/forum/t/7/rules#reply-2');
    expect(container.querySelector('blockquote')).toHaveTextContent('Risk 1 %');
  });

  it('renders a plain blockquote without a link when the quote attributes are not valid', () => {
    const container = view('<blockquote data-quote="ada" data-quote-link="javascript:alert(1)"><p>q</p></blockquote>');

    expect(screen.queryByRole('link')).not.toBeInTheDocument();
    expect(container.querySelector('blockquote')?.getAttribute('data-quote')).toBeNull();
  });
});
