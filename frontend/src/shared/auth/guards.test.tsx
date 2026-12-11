import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { useAuthStore } from './authStore';
import { RequireAuth, RequirePerm, StaffMfaGate } from './guards';

const user = { id: 'u1', handle: 'h', displayName: 'H', roles: [], perms: ['USER_MANAGE'], mfa: false };

function Where() {
  const { pathname, search } = useLocation();
  return <div>at {pathname + search}</div>;
}

function renderAt(path: string, guard: React.ReactElement) {
  render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route element={guard}>
          <Route path="/secret" element={<div>secret</div>} />
        </Route>
        <Route path="*" element={<Where />} />
      </Routes>
    </MemoryRouter>,
  );
}

describe('route guards', () => {
  afterEach(() => useAuthStore.setState({ accessToken: null, user: null, ready: false }));

  it('RequireAuth sends a guest to login with the next address when the session is restored', () => {
    useAuthStore.setState({ ready: true });
    renderAt('/secret?x=1', <RequireAuth />);
    expect(screen.getByText('at /login?next=%2Fsecret%3Fx%3D1')).toBeInTheDocument();
  });

  it('RequireAuth shows nothing of the page while the session is being restored', () => {
    renderAt('/secret', <RequireAuth />);
    expect(screen.queryByText('secret')).not.toBeInTheDocument();
    expect(screen.queryByText(/^at /)).not.toBeInTheDocument();
  });

  it('RequireAuth lets a signed-in member through', () => {
    useAuthStore.setState({ ready: true, user });
    renderAt('/secret', <RequireAuth />);
    expect(screen.getByText('secret')).toBeInTheDocument();
  });

  it('RequirePerm lets a member with one of the permissions through', () => {
    useAuthStore.setState({ ready: true, user });
    renderAt('/secret', <RequirePerm perm={['FORUM_MODERATE', 'USER_MANAGE']} />);
    expect(screen.getByText('secret')).toBeInTheDocument();
  });

  it('RequirePerm sends a member without the permission to the home page', () => {
    useAuthStore.setState({ ready: true, user });
    renderAt('/secret', <RequirePerm perm="SITE_SETTINGS" />);
    expect(screen.getByText('at /')).toBeInTheDocument();
  });

  it('RequirePerm sends a guest to login', () => {
    useAuthStore.setState({ ready: true });
    renderAt('/secret', <RequirePerm perm="USER_MANAGE" />);
    expect(screen.getByText('at /login?next=%2Fsecret')).toBeInTheDocument();
  });
});

describe('StaffMfaGate', () => {
  const staff = { ...user, roles: ['ADMIN'], mfa: false };
  afterEach(() => useAuthStore.setState({ accessToken: null, user: null, ready: false }));

  it('sends a staff account without the second factor to the setup page from any route', () => {
    useAuthStore.setState({ ready: true, user: staff });
    renderAt('/secret', <StaffMfaGate />);
    expect(screen.getByText('at /account/totp-setup')).toBeInTheDocument();
  });

  it('lets a staff account that passed the second factor through', () => {
    useAuthStore.setState({ ready: true, user: { ...staff, mfa: true } });
    renderAt('/secret', <StaffMfaGate />);
    expect(screen.getByText('secret')).toBeInTheDocument();
  });

  it('lets a member without the second factor through', () => {
    useAuthStore.setState({ ready: true, user: { ...user, roles: ['MEMBER'] } });
    renderAt('/secret', <StaffMfaGate />);
    expect(screen.getByText('secret')).toBeInTheDocument();
  });
});
