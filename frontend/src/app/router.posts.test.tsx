import { render, screen } from '@testing-library/react';
import { Outlet, RouterProvider, createMemoryRouter } from 'react-router-dom';
import { routes } from './router';

// The real route table with stand-ins for the layout and the lazy groups: only the addresses are under test.
vi.mock('./layouts/PublicLayout', () => ({ PublicLayout: () => <Outlet /> }));
vi.mock('./groups/lazyGroups', () => {
  const Group = (props: { page?: string }) => <p>group {props.page ?? 'all'}</p>;
  return {
    PublicGroup: Group,
    AuthGroup: Group,
    AccountGroup: Group,
    AdminGroup: Group,
    ForumWriteGroup: Group,
    JournalGroup: Group,
  };
});

function renderAt(path: string) {
  const router = createMemoryRouter(routes, { initialEntries: [path] });
  render(<RouterProvider router={router} />);
  return router;
}

describe('router (CMS-12 addresses)', () => {
  it.each([
    ['/posts', '/posts/', 'posts'],
    ['/posts/position-sizing', '/posts/position-sizing/', 'post'],
    ['/series/risk-basics', '/series/risk-basics/', 'series'],
    ['/about', '/about/', 'sitePage'],
    ['/subscribe', '/subscribe/', 'subscribe'],
    ['/topics/risk-management', '/topics/risk-management/', 'topic'],
    ['/gotchas', '/gotchas/', 'gotchas'],
    ['/search', '/search/', 'search'],
  ])('replaces %s with its slash form when the slash is missing', async (from, to, page) => {
    const router = renderAt(`${from}?ref=x`);

    expect(await screen.findByText(`group ${page}`)).toBeInTheDocument();
    expect(router.state.location.pathname).toBe(to);
    expect(router.state.location.search).toBe('?ref=x');
  });

  it('keeps the address when the slash form is opened', async () => {
    const router = renderAt('/posts/position-sizing/');

    expect(await screen.findByText('group post')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/posts/position-sizing/');
  });

  it('leaves the confirm address without a slash when it is opened', async () => {
    const router = renderAt('/subscribe/confirm');

    expect(await screen.findByText('group subscribeConfirm')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/subscribe/confirm');
  });
});
