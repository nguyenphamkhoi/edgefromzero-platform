import { fireEvent, render, screen } from '@testing-library/react';
import { buildToc } from '../headings';
import { PostBody } from './PostBody';

function renderBody(html: string, youtubeId: string | null = 'dQw4w9WgXcQ') {
  return render(<PostBody html={html} toc={buildToc(html)} youtubeId={youtubeId} />);
}

describe('PostBody', () => {
  it('shows the video thumbnail and creates the iframe only when the placeholder is clicked', () => {
    const { container } = renderBody('<div data-youtube-id="dQw4w9WgXcQ"></div>');

    expect(container.querySelector('iframe')).toBeNull();
    expect(container.querySelector('img')?.getAttribute('src')).toContain('i.ytimg.com');

    fireEvent.click(screen.getByRole('button', { name: /play video/i }));

    expect(container.querySelector('iframe')?.getAttribute('src')).toContain('youtube-nocookie.com');
  });

  it('renders a callout as a labelled aside when the body holds one', () => {
    renderBody('<div data-callout="warning"><p>Mind the spread.</p></div>');

    expect(screen.getByRole('complementary', { name: 'Warning' })).toHaveTextContent('Mind the spread.');
  });

  it('renders code with its copy button when the body holds a code block', () => {
    renderBody('<pre><code class="language-python">print(1)</code></pre>');

    expect(screen.getByRole('button', { name: 'Copy python code' })).toBeInTheDocument();
  });

  it('gives each heading its id and turns the marker into a link when the post has a video', () => {
    renderBody('<h2>Setup [t=1:05]</h2><h2>Setup</h2>');

    const headings = screen.getAllByRole('heading', { level: 2 });
    expect(headings.map((h) => h.id)).toEqual(['setup', 'setup-2']);
    expect(headings[0]).not.toHaveTextContent('[t=');
    const link = screen.getByRole('link', { name: '▶ 1:05' });
    expect(link).toHaveAttribute('href', 'https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=65s');
  });

  it('keeps the spaces around inline code when a heading has no marker', () => {
    renderBody('<h2>Using <code>atr</code> today</h2>');

    expect(screen.getByRole('heading', { level: 2 })).toHaveTextContent('Using atr today');
  });

  it('removes the marker and draws no link when the post has no video', () => {
    renderBody('<h3>Exit rules [t=12:00]</h3>', null);

    expect(screen.getByRole('heading', { level: 3 })).toHaveTextContent(/^Exit rules$/);
    expect(screen.queryByRole('link')).toBeNull();
  });
});
