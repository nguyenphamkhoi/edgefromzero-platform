import { render, screen, waitFor } from '@testing-library/react';
import axios from 'axios';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { fakeToken } from '../../../test/fakeToken';
import { useAuthStore } from '../../../shared/auth/authStore';
import { useMfaTicketStore } from '../mfaTicketStore';
import { OAuthCompletePage } from './OAuthCompletePage';

function Where({ label }: { label: string }) {
  const { hash, search } = useLocation();
  return (
    <p>
      {label}
      {hash}
      {search}
    </p>
  );
}

function renderPage(url: string) {
  return render(
    <MemoryRouter initialEntries={[url]}>
      <Routes>
        <Route path="/auth/complete" element={<OAuthCompletePage />} />
        <Route path="/login/totp" element={<Where label="Second step" />} />
        <Route path="/login" element={<Where label="Log in" />} />
        <Route path="/forum/threads/7" element={<p>Forum thread</p>} />
        <Route path="/" element={<p>Home</p>} />
      </Routes>
    </MemoryRouter>,
  );
}

beforeEach(() => {
  sessionStorage.clear();
  useAuthStore.getState().clear();
  useMfaTicketStore.getState().clear();
});
afterEach(() => vi.restoreAllMocks());

describe('OAuthCompletePage', () => {
  it('stores the ticket and goes to the second step without keeping it in the URL when the fragment has a ticket', async () => {
    const post = vi.spyOn(axios, 'post');

    renderPage('/auth/complete#mfaTicket=abc123');

    expect(await screen.findByText('Second step')).toBeInTheDocument();
    expect(screen.queryByText(/abc123/)).not.toBeInTheDocument();
    expect(useMfaTicketStore.getState().ticket).toBe('abc123');
    expect(post).not.toHaveBeenCalled();
  });

  it('refreshes the session and goes home when the server only set the cookie', async () => {
    const token = fakeToken({ sub: 'u1' });
    const post = vi.spyOn(axios, 'post').mockResolvedValue({ data: { accessToken: token } });

    renderPage('/auth/complete');

    expect(await screen.findByText('Home')).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/api/v1/auth/refresh', undefined, { withCredentials: true });
    expect(useAuthStore.getState().accessToken).toBe(token);
  });

  it('goes to the page kept before the provider round trip when the session is refreshed', async () => {
    sessionStorage.setItem('efz.oauthNext', '/forum/threads/7');
    vi.spyOn(axios, 'post').mockResolvedValue({ data: { accessToken: fakeToken({ sub: 'u1' }) } });

    renderPage('/auth/complete');

    expect(await screen.findByText('Forum thread')).toBeInTheDocument();
    expect(sessionStorage.getItem('efz.oauthNext')).toBeNull();
  });

  it('carries the page kept before the round trip to the second step when a ticket arrives', async () => {
    sessionStorage.setItem('efz.oauthNext', '/forum/threads/7');

    renderPage('/auth/complete#mfaTicket=abc123');

    expect(await screen.findByText(/Second step/)).toHaveTextContent('?next=%2Fforum%2Fthreads%2F7');
    expect(sessionStorage.getItem('efz.oauthNext')).toBeNull();
  });

  it('ignores a kept page that is not a path inside the site when the session is refreshed', async () => {
    sessionStorage.setItem('efz.oauthNext', '//evil.example');
    vi.spyOn(axios, 'post').mockResolvedValue({ data: { accessToken: fakeToken({ sub: 'u1' }) } });

    renderPage('/auth/complete');

    expect(await screen.findByText('Home')).toBeInTheDocument();
  });

  it('shows the sign-in failure and a way back when the server reports an error', async () => {
    const post = vi.spyOn(axios, 'post');

    renderPage('/auth/complete?error=OAUTH_FAILED');

    expect(await screen.findByRole('alert')).toHaveTextContent('We could not sign you in with that provider.');
    expect(screen.getByRole('link', { name: 'Back to log in' })).toHaveAttribute('href', '/login');
    expect(post).not.toHaveBeenCalled();
  });

  it('shows that registration is closed and refreshes nothing when the error is REGISTRATION_CLOSED', async () => {
    const post = vi.spyOn(axios, 'post');

    renderPage('/auth/complete?error=REGISTRATION_CLOSED');

    expect(await screen.findByRole('alert')).toHaveTextContent('Registration is closed at the moment.');
    expect(screen.getByRole('heading', { name: 'Registration is closed' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Back to log in' })).toHaveAttribute('href', '/login');
    expect(post).not.toHaveBeenCalled();
  });

  it('shows the sign-in failure when the refresh is refused', async () => {
    vi.spyOn(axios, 'post').mockRejectedValue(new Error('401'));

    renderPage('/auth/complete');

    await waitFor(() => expect(screen.getByRole('alert')).toBeInTheDocument());
    expect(useAuthStore.getState().accessToken).toBeNull();
  });
});
