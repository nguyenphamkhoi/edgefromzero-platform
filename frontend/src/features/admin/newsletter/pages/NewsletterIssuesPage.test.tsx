import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { apiClient } from '../../../../shared/api/client';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { NewsletterIssueListItem, NewsletterIssuePage } from '../types';
import { NewsletterIssuesPage } from './NewsletterIssuesPage';

const admin = { id: 'u1', handle: 'ada', displayName: 'Ada', roles: ['ADMIN'], perms: ['NEWSLETTER_SEND'], mfa: true };

const row = (over: Partial<NewsletterIssueListItem>): NewsletterIssueListItem => ({
  id: 'i1',
  subject: 'Issue',
  status: 'DRAFT',
  recipientCount: 0,
  queuedCount: 0,
  sentCount: 0,
  failedCount: 0,
  startedAt: null,
  finishedAt: null,
  createdAt: '2026-12-11T10:00:00Z',
  ...over,
});

const page: NewsletterIssuePage = {
  items: [
    row({ id: 'i3', subject: 'December notes' }),
    row({ id: 'i2', subject: 'Breakout rules', status: 'SENDING', recipientCount: 10, sentCount: 3, queuedCount: 7 }),
    row({ id: 'i1', subject: 'First issue', status: 'SENT', recipientCount: 8, sentCount: 8 }),
  ],
  page: 0,
  size: 20,
  total: 3,
};

function renderList() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <NewsletterIssuesPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => useAuthStore.setState({ user: admin }));
afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('NewsletterIssuesPage', () => {
  it('shows each issue with its status chip and the progress of a send when the list loads', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: page });

    renderList();

    const draft = (await screen.findByRole('link', { name: 'December notes' })).closest('tr')!;
    expect(within(draft).getByText('Draft')).toBeInTheDocument();
    expect(within(draft).queryByText(/sent$/)).toBeNull();
    const sending = screen.getByRole('link', { name: 'Breakout rules' }).closest('tr')!;
    expect(within(sending).getByText('Sending')).toBeInTheDocument();
    expect(within(sending).getByText('3 of 10 sent')).toBeInTheDocument();
    const sent = screen.getByRole('link', { name: 'First issue' }).closest('tr')!;
    expect(within(sent).getByText('Sent')).toBeInTheDocument();
    expect(within(sent).getByText('8 of 8 sent')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Breakout rules' })).toHaveAttribute('href', '/admin/newsletter/i2');
    expect(screen.getByRole('button', { name: 'New issue' })).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/api/v1/admin/newsletter/issues', { params: { page: 0, size: 20 } });
  });

  it('shows the warning instead of the table when the member lacks NEWSLETTER_SEND', () => {
    useAuthStore.setState({ user: { ...admin, perms: ['POST_WRITE'] } });
    const get = vi.spyOn(apiClient, 'get');

    renderList();

    expect(screen.getByText('You may not send the newsletter.')).toBeInTheDocument();
    expect(get).not.toHaveBeenCalled();
  });
});
