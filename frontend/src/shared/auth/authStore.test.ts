import { fakeToken } from '../../test/fakeToken';
import { decodeUser, useAuthStore } from './authStore';

describe('authStore', () => {
  beforeEach(() => {
    useAuthStore.setState({ accessToken: null, user: null, ready: false });
  });

  it('decodes the user from the token claims when a session is set', () => {
    const token = fakeToken({
      sub: 'u1',
      handle: 'khoi',
      displayName: 'Khôi',
      roles: ['MEMBER'],
      perms: ['POST_WRITE'],
      mfa: true,
    });

    useAuthStore.getState().setSession(token);

    const state = useAuthStore.getState();
    expect(state.accessToken).toBe(token);
    expect(state.user).toEqual({
      id: 'u1',
      handle: 'khoi',
      displayName: 'Khôi',
      roles: ['MEMBER'],
      perms: ['POST_WRITE'],
      mfa: true,
    });
  });

  it('empties the session when clear is called', () => {
    useAuthStore.getState().setSession(fakeToken({ sub: 'u1' }));

    useAuthStore.getState().clear();

    expect(useAuthStore.getState().accessToken).toBeNull();
    expect(useAuthStore.getState().user).toBeNull();
  });

  it('returns no user when the token is malformed', () => {
    expect(decodeUser('not-a-token')).toBeNull();
  });

  it('writes nothing to localStorage or sessionStorage when a session is set and cleared', () => {
    useAuthStore.getState().setSession(fakeToken({ sub: 'u1' }));
    useAuthStore.getState().clear();

    expect(localStorage.length).toBe(0);
    expect(sessionStorage.length).toBe(0);
  });
});
