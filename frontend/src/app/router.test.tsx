import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { useAuthStore } from '../shared/auth/authStore';
import { RequirePerm } from '../shared/auth/guards';
import { ADMIN_ENTRY_PERMS } from './router';

function renderAdminEntry(perms: string[]) {
  useAuthStore.setState({
    ready: true,
    user: { id: 'u1', handle: 'h', displayName: 'H', roles: [], perms, mfa: true },
  });
  render(
    <MemoryRouter initialEntries={['/admin']}>
      <Routes>
        <Route element={<RequirePerm perm={ADMIN_ENTRY_PERMS} />}>
          <Route path="/admin" element={<div>admin area</div>} />
        </Route>
        <Route path="/" element={<div>home</div>} />
      </Routes>
    </MemoryRouter>,
  );
}

describe('ADMIN_ENTRY_PERMS', () => {
  afterEach(() => useAuthStore.setState({ accessToken: null, user: null, ready: false }));

  it.each([['POST_WRITE'], ['MODERATION_QUEUE'], ['DASHBOARD_VIEW'], ['TEMPLATE_EDIT'], ['NEWSLETTER_SEND']])(
    'opens the admin area when the member holds only %s',
    (perm) => {
      renderAdminEntry([perm]);
      expect(screen.getByText('admin area')).toBeInTheDocument();
    },
  );

  it('sends a member to the home page when the member holds no staff permission', () => {
    renderAdminEntry(['POST_SUBMIT']);
    expect(screen.getByText('home')).toBeInTheDocument();
  });
});
