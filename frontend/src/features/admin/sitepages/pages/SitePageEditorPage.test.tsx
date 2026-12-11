import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { RichTextEditorProps } from '../../../../shared/richtext/editor/RichTextEditor';
import type { SitePageView } from '../types';
import { SitePageEditorPage } from './SitePageEditorPage';

// The TipTap editor has its own tests; here a plain text area stands in for it.
vi.mock('../../../../shared/richtext/LazyRichTextEditor', () => ({
  LazyRichTextEditor: ({ value, onChange, label }: RichTextEditorProps) => (
    <textarea aria-label={label} defaultValue={value} onChange={(e) => onChange(e.target.value)} />
  ),
}));

const admin = { id: 'u1', handle: 'ada', displayName: 'Ada', roles: ['ADMIN'], perms: ['SITE_SETTINGS'], mfa: true };

const about: SitePageView = {
  slug: 'about',
  title: 'About',
  bodyHtml: '<p>Placeholder</p>',
  version: 2,
  updatedAt: '2026-12-11T10:00:00Z',
};

function renderAt(path: string) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="/admin/pages/:slug" element={<SitePageEditorPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => useAuthStore.setState({ user: admin }));
afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('SitePageEditorPage', () => {
  it('saves the title and text with the loaded version when the form is valid', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: about });
    const put = vi
      .spyOn(apiClient, 'put')
      .mockResolvedValue({ data: { ...about, title: 'About us', bodyHtml: '<p>Hi</p>', version: 3 } });
    const user = userEvent.setup();
    renderAt('/admin/pages/about');

    const title = await screen.findByLabelText('Title');
    await user.clear(title);
    await user.type(title, 'About us');
    const text = screen.getByRole('textbox', { name: 'Text' });
    await user.clear(text);
    await user.type(text, '<p>Hi</p>');
    await user.click(screen.getByRole('button', { name: 'Save' }));

    expect(await screen.findByRole('status')).toHaveTextContent('The page is saved and live.');
    expect(put).toHaveBeenCalledWith('/api/v1/admin/pages/about', {
      title: 'About us',
      bodyHtml: '<p>Hi</p>',
      version: 2,
    });
  });

  it('shows the field message and sends nothing when the title is blank', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: about });
    const put = vi.spyOn(apiClient, 'put');
    const user = userEvent.setup();
    renderAt('/admin/pages/about');

    await user.clear(await screen.findByLabelText('Title'));
    await user.click(screen.getByRole('button', { name: 'Save' }));

    expect(await screen.findByText('Enter a title.')).toBeInTheDocument();
    expect(put).not.toHaveBeenCalled();
  });

  it('explains the conflict and loads the latest version when another save came first', async () => {
    const get = vi
      .spyOn(apiClient, 'get')
      .mockResolvedValueOnce({ data: about })
      .mockResolvedValue({ data: { ...about, title: 'Their title', version: 3 } });
    vi.spyOn(apiClient, 'put').mockRejectedValue(
      new ApiError(409, 'PAGE_VERSION_CONFLICT', errorMessage('PAGE_VERSION_CONFLICT')),
    );
    const user = userEvent.setup();
    renderAt('/admin/pages/about');

    await user.type(await screen.findByLabelText('Title'), '!');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Someone saved this page after you opened it.');
    await user.click(screen.getByRole('button', { name: 'Load the latest version' }));

    await waitFor(() => expect(screen.getByLabelText('Title')).toHaveValue('Their title'));
    expect(get).toHaveBeenCalledTimes(2);
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('shows the not-found message when the slug is not a site page', async () => {
    vi.spyOn(apiClient, 'get').mockRejectedValue(new ApiError(404, 'NOT_FOUND', errorMessage('NOT_FOUND')));

    renderAt('/admin/pages/contact');

    expect(await screen.findByRole('alert')).toHaveTextContent('We could not find what you asked for.');
  });

  it('shows the warning instead of the form when the member lacks SITE_SETTINGS', () => {
    useAuthStore.setState({ user: { ...admin, perms: ['POST_WRITE'] } });
    const get = vi.spyOn(apiClient, 'get');

    renderAt('/admin/pages/about');

    expect(screen.getByText('You may not edit the site pages.')).toBeInTheDocument();
    expect(get).not.toHaveBeenCalled();
  });
});
