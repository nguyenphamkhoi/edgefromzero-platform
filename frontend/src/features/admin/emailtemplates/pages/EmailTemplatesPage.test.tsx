import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { apiClient } from '../../../../shared/api/client';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { EmailTemplateListItem } from '../types';
import { EmailTemplatesPage } from './EmailTemplatesPage';

const admin = { id: 'u1', handle: 'ada', displayName: 'Ada', roles: ['ADMIN'], perms: ['TEMPLATE_EDIT'], mfa: true };

const templates: EmailTemplateListItem[] = [
  {
    code: 'VERIFY_EMAIL',
    subject: 'Verify your email',
    variables: ['displayName', 'link'],
    edited: true,
    updatedAt: '2026-12-11T10:00:00Z',
  },
  {
    code: 'NOTIFY_DIGEST',
    subject: 'Your digest',
    variables: ['displayName'],
    edited: false,
    updatedAt: '2026-12-01T10:00:00Z',
  },
];

function renderList() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <EmailTemplatesPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => useAuthStore.setState({ user: admin }));
afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('EmailTemplatesPage', () => {
  it('lists each template with a link to its editor and the edited tag when the list loads', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: templates });

    renderList();

    const link = await screen.findByRole('link', { name: 'VERIFY_EMAIL' });
    expect(link).toHaveAttribute('href', '/admin/email-templates/VERIFY_EMAIL');
    const editedRow = link.closest('tr')!;
    expect(within(editedRow).getByText('Edited')).toBeInTheDocument();
    const defaultRow = screen.getByRole('link', { name: 'NOTIFY_DIGEST' }).closest('tr')!;
    expect(within(defaultRow).getByText('Default')).toBeInTheDocument();
  });

  it('shows the warning instead of the table when the member lacks TEMPLATE_EDIT', () => {
    useAuthStore.setState({ user: { ...admin, perms: ['SITE_SETTINGS'] } });
    const get = vi.spyOn(apiClient, 'get');

    renderList();

    expect(screen.getByText('You may not edit the email templates.')).toBeInTheDocument();
    expect(get).not.toHaveBeenCalled();
  });
});
