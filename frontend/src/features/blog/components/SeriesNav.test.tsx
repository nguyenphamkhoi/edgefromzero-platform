import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import type { PublicPost } from '../types';
import { SeriesNav } from './SeriesNav';

const post: PublicPost = {
  id: '0193b5a0-0000-7000-8000-00000000c014',
  slug: 'sizing',
  title: 'Sizing',
  displayTitle: 'Sizing',
  kind: 'article',
  excerpt: 'An excerpt that is long enough to pass the fifty character rule.',
  coverUrl: null,
  coverAlt: null,
  topics: [],
  publishedAt: '2026-12-01T10:00:00Z',
  readingMinutes: 4,
  errorText: null,
  bodyHtml: '<p>Text</p>',
  youtubeId: null,
  repoRef: null,
  repoUrl: null,
  updatedAt: null,
  author: null,
};

function renderNav(value: PublicPost) {
  return render(
    <MemoryRouter>
      <SeriesNav post={value} />
    </MemoryRouter>,
  );
}

describe('SeriesNav', () => {
  it('renders nothing when the post is in no series', () => {
    const { container } = renderNav(post);

    expect(container).toBeEmptyDOMElement();
  });

  it('shows lesson n of m with the series link and the previous and next lessons when the post is a lesson', () => {
    renderNav({
      ...post,
      series: {
        slug: 'risk-basics',
        title: 'Risk basics',
        position: 2,
        total: 8,
        previous: { slug: 'stops', title: 'Stops' },
        next: { slug: 'targets', title: 'Targets' },
      },
    });

    const nav = screen.getByRole('navigation', { name: 'Series' });
    expect(nav).toHaveTextContent('Lesson 2 of 8 in Risk basics');
    expect(screen.getByRole('link', { name: 'Risk basics' })).toHaveAttribute('href', '/series/risk-basics/');
    expect(screen.getByRole('link', { name: /Previous: Stops/ })).toHaveAttribute('href', '/posts/stops/');
    expect(screen.getByRole('link', { name: /Next: Targets/ })).toHaveAttribute('href', '/posts/targets/');
  });

  it('shows no previous link when the post is the first lesson', () => {
    renderNav({
      ...post,
      series: { slug: 's', title: 'S', position: 1, total: 1, previous: null, next: null },
    });

    expect(screen.getByRole('navigation', { name: 'Series' })).toHaveTextContent('Lesson 1 of 1');
    expect(screen.queryByRole('link', { name: /Previous/ })).toBeNull();
    expect(screen.queryByRole('link', { name: /Next/ })).toBeNull();
  });
});
