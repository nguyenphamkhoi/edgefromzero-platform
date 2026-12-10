import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import { ExportDownloadPage } from './ExportDownloadPage';

function renderPage(entry: string) {
  const queryClient = new QueryClient({ defaultOptions: { mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[entry]}>
        <ExportDownloadPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  URL.createObjectURL = vi.fn(() => 'blob:export');
  URL.revokeObjectURL = vi.fn();
});

afterEach(() => vi.restoreAllMocks());

describe('ExportDownloadPage', () => {
  it('posts the token of the fragment once and saves the ZIP under the server filename when the answer is 200', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({
      data: new ArrayBuffer(3),
      headers: { 'content-disposition': 'attachment; filename="edgefromzero-export-2026-12-10.zip"' },
    });
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
    renderPage('/account/export#token=abc123');

    expect(await screen.findByRole('heading', { name: 'Your download has started' })).toBeInTheDocument();
    expect(post).toHaveBeenCalledTimes(1);
    expect(post).toHaveBeenCalledWith(
      '/api/v1/public/exports/download',
      { token: 'abc123' },
      expect.objectContaining({ responseType: 'arraybuffer' }),
    );
    await waitFor(() => expect(click).toHaveBeenCalledTimes(1));
    expect(URL.createObjectURL).toHaveBeenCalledTimes(1);
  });

  it('shows the invalid-link panel when the answer is TOKEN_INVALID', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(new ApiError(400, 'TOKEN_INVALID', 'x'));
    renderPage('/account/export#token=used');

    expect(await screen.findByRole('heading', { name: 'This link is invalid or expired' })).toBeInTheDocument();
    expect(screen.getByRole('alert')).toHaveTextContent('This link is invalid or expired.');
    expect(screen.getByRole('link', { name: 'Go to privacy' })).toHaveAttribute('href', '/account/privacy');
  });

  it('shows the invalid-link panel and posts nothing when the fragment has no token', () => {
    const post = vi.spyOn(apiClient, 'post');
    renderPage('/account/export');

    expect(screen.getByRole('heading', { name: 'This link is invalid or expired' })).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });
});
