import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { apiClient } from '../../../../shared/api/client';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { AuditLogPage as Page } from '../types';
import { AuditLogPage } from './AuditLogPage';

const admin = { id: 'u1', handle: 'root', displayName: 'Root', roles: ['ADMIN'], perms: ['AUDIT_READ'], mfa: true };

const page: Page = {
  page: 0,
  size: 50,
  total: 1,
  items: [
    {
      id: '1',
      occurredAt: '2026-12-07T10:00:00Z',
      actorLabel: 'root',
      action: 'user.roles-changed',
      targetType: 'user',
      targetId: '42',
      ip: '203.0.113.9',
      before: { roles: ['MEMBER'] },
      after: { roles: ['<b>ADMIN</b>'] },
      module: 'identity',
    },
  ],
};

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <AuditLogPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => useAuthStore.setState({ user: admin }));
afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('AuditLogPage', () => {
  it('lists the rows and sets the title when the member may read the log', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: page });

    renderPage();

    expect(await screen.findByText('user.roles-changed')).toBeInTheDocument();
    expect(screen.getByText('user 42')).toBeInTheDocument();
    expect(screen.getByText('203.0.113.9')).toBeInTheDocument();
    expect(document.title).toBe('Audit log · EdgeFromZero');
    expect(get).toHaveBeenCalledWith(
      '/api/v1/admin/audit-log',
      expect.objectContaining({ params: expect.objectContaining({ page: 0, size: 50 }) }),
    );
  });

  it('shows before and after as plain text when a row is expanded', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: page });
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('user.roles-changed');

    await user.click(screen.getByRole('button', { name: /expand row/i }));

    expect(screen.getByTestId('audit-before')).toHaveTextContent('"MEMBER"');
    expect(screen.getByTestId('audit-after')).toHaveTextContent('<b>ADMIN</b>');
    expect(screen.getByTestId('audit-after').querySelector('b')).toBeNull();
  });

  it('asks the server for the filtered page when the filter form is submitted', async () => {
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: page });
    const user = userEvent.setup();
    renderPage();
    await screen.findByText('user.roles-changed');

    await user.type(screen.getByLabelText('Action'), 'user.banned');
    await user.type(screen.getByLabelText('Target id'), '7');
    await user.click(screen.getByRole('button', { name: 'Filter' }));

    await waitFor(() =>
      expect(get).toHaveBeenLastCalledWith(
        '/api/v1/admin/audit-log',
        expect.objectContaining({ params: expect.objectContaining({ action: 'user.banned', targetId: '7', page: 0 }) }),
      ),
    );
  });

  it('shows an error message when the request fails', async () => {
    vi.spyOn(apiClient, 'get').mockRejectedValue(new Error('boom'));

    renderPage();

    expect(await screen.findByText('The audit log could not be loaded.')).toBeInTheDocument();
  });

  it('shows no table and sends no request when the member lacks AUDIT_READ', () => {
    useAuthStore.setState({ user: { ...admin, perms: [] } });
    const get = vi.spyOn(apiClient, 'get');

    renderPage();

    expect(screen.getByText('You may not read the audit log.')).toBeInTheDocument();
    expect(get).not.toHaveBeenCalled();
  });
});
