import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation, useParams } from 'react-router-dom';
import { blogKeys } from './api';
import type { PublicPost } from './types';
import { useCanonicalSlug } from './useCanonicalSlug';

const post = { slug: 'new-name', title: 'Risk' } as PublicPost;

function Probe({ post: loaded }: { post: PublicPost | undefined }) {
  const { slug = '' } = useParams();
  const location = useLocation();
  useCanonicalSlug(slug, loaded);
  return <div data-testid="where">{`${location.pathname}${location.search}${location.hash}`}</div>;
}

function renderAt(path: string, loaded: PublicPost | undefined) {
  const queryClient = new QueryClient();
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="posts/:slug" element={<Probe post={loaded} />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
  return queryClient;
}

describe('useCanonicalSlug', () => {
  it('replaces the address with the post own slug and seeds its query when an old slug redirected', async () => {
    const queryClient = renderAt('/posts/old-name/?ref=x#fix', post);

    expect(await screen.findByText('/posts/new-name/?ref=x#fix')).toBeInTheDocument();
    expect(queryClient.getQueryData(blogKeys.post('new-name'))).toBe(post);
  });

  it('keeps the address when the slug is the route slug', () => {
    renderAt('/posts/new-name/', post);

    expect(screen.getByTestId('where')).toHaveTextContent('/posts/new-name/');
  });

  it('keeps the address when the post is not loaded yet', () => {
    renderAt('/posts/old-name/', undefined);

    expect(screen.getByTestId('where')).toHaveTextContent('/posts/old-name/');
  });
});
