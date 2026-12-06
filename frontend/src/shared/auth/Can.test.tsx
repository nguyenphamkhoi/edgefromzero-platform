import { render, screen } from '@testing-library/react';
import { Can } from './Can';
import { useAuthStore } from './authStore';

const user = { id: 'u1', handle: 'h', displayName: 'H', roles: [], perms: ['POST_WRITE'], mfa: false };

describe('Can', () => {
  afterEach(() => useAuthStore.setState({ accessToken: null, user: null }));

  it('shows its children when the member has the permission', () => {
    useAuthStore.setState({ user });
    render(<Can perm="POST_WRITE">visible</Can>);
    expect(screen.getByText('visible')).toBeInTheDocument();
  });

  it('shows the fallback when the member lacks the permission', () => {
    useAuthStore.setState({ user });
    render(
      <Can perm="USER_MANAGE" fallback="nope">
        visible
      </Can>,
    );
    expect(screen.queryByText('visible')).not.toBeInTheDocument();
    expect(screen.getByText('nope')).toBeInTheDocument();
  });

  it('shows nothing when nobody is signed in', () => {
    render(<Can perm="POST_WRITE">visible</Can>);
    expect(screen.queryByText('visible')).not.toBeInTheDocument();
  });
});
