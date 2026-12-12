import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { useAuthStore } from '../../shared/auth/authStore';
import { AdminLayout } from './AdminLayout';

function renderLayout() {
  return render(
    <MemoryRouter>
      <AdminLayout />
    </MemoryRouter>,
  );
}

const staff = { id: 'u1', handle: 'root', displayName: 'Root', roles: ['AUTHOR'], mfa: true };

afterEach(() => useAuthStore.setState({ accessToken: null, user: null }));

describe('AdminLayout', () => {
  it('shows the Overview item when the member holds DASHBOARD_VIEW', () => {
    useAuthStore.setState({ user: { ...staff, perms: ['DASHBOARD_VIEW', 'POST_WRITE'] } });

    renderLayout();

    expect(screen.getByRole('link', { name: 'Overview' })).toHaveAttribute('href', '/admin');
  });

  it('hides the Overview item when the member lacks DASHBOARD_VIEW', () => {
    useAuthStore.setState({ user: { ...staff, perms: ['POST_WRITE'] } });

    renderLayout();

    expect(screen.queryByRole('link', { name: 'Overview' })).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Posts' })).toBeInTheDocument();
  });
});
