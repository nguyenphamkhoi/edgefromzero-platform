import { render, screen } from '@testing-library/react';
import { Outlet, RouterProvider, createMemoryRouter } from 'react-router-dom';
import { routes } from './router';

// The real route table; the layout keeps a marker so the test sees that the boundary sits inside it, and the public
// group throws while rendering, as a broken lazy chunk would.
vi.mock('./layouts/PublicLayout', () => ({
  PublicLayout: () => (
    <div>
      <p>site header</p>
      <Outlet />
    </div>
  ),
}));
vi.mock('./groups/lazyGroups', () => {
  const Group = (props: { page?: string }) => <p>group {props.page ?? 'all'}</p>;
  const Broken = (): never => {
    throw new Error('secret stack detail at PostPage.tsx:42');
  };
  return {
    PublicGroup: Broken,
    AuthGroup: Group,
    AccountGroup: Group,
    AdminGroup: Group,
    ForumWriteGroup: Group,
    JournalGroup: Group,
  };
});

describe('RouteErrorPage', () => {
  beforeEach(() => vi.spyOn(console, 'error').mockImplementation(() => undefined));
  afterEach(() => vi.restoreAllMocks());

  it('shows the error page with a link home and without the error text when a route group throws', async () => {
    const router = createMemoryRouter(routes, { initialEntries: ['/posts/some-post/'] });

    render(<RouterProvider router={router} />);

    expect(await screen.findByText('Something went wrong')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Back to the home page' })).toHaveAttribute('href', '/');
    expect(screen.getByText('site header')).toBeInTheDocument();
    expect(document.body.textContent).not.toContain('secret stack detail');
    expect(document.body.textContent).not.toContain('PostPage.tsx');
    expect(document.title).toBe('Something went wrong · EdgeFromZero');
  });
});
