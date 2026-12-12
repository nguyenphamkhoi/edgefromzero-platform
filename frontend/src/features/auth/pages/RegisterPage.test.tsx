import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { apiClient } from '../../../shared/api/client';
import type { PublicSite } from '../../site/types';
import { RegisterPage } from './RegisterPage';

const openSite: PublicSite = {
  name: 'EdgeFromZero',
  tagline: '',
  description: '',
  socialLinks: [],
  banner: null,
  registrationOpen: true,
  betaBadge: true,
  beta: true,
};

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <RegisterPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

async function fillAndSubmit(handle = 'bob_1') {
  const user = userEvent.setup();
  await user.type(screen.getByLabelText('Email'), 'bob@example.com');
  await user.type(screen.getByLabelText('Display name'), 'Bob');
  await user.type(screen.getByLabelText('Handle'), handle);
  await user.type(screen.getByLabelText('Password'), 'a-long-password');
  await user.click(screen.getByRole('button', { name: 'Create account' }));
}

/** Answers the public site data with `site`, and every other read (the OAuth providers) with an empty list. */
function mockReads(site: PublicSite) {
  vi.spyOn(apiClient, 'get').mockImplementation((url: string) =>
    Promise.resolve({ data: url === '/api/v1/public/site' ? site : [] }),
  );
}

beforeEach(() => mockReads(openSite));
afterEach(() => vi.restoreAllMocks());

describe('RegisterPage', () => {
  it('sets the page title when it renders', () => {
    renderPage();

    expect(document.title).toBe('Register · EdgeFromZero');
  });

  it('hides the honeypot from keyboard and screen readers when it renders', () => {
    renderPage();

    const field = screen.getByTestId('honeypot').querySelector('input');
    expect(screen.getByTestId('honeypot')).toHaveAttribute('aria-hidden', 'true');
    expect(field).toHaveAttribute('tabindex', '-1');
    expect(field).toHaveValue('');
  });

  it('shows field messages and sends nothing when the form is invalid', async () => {
    const post = vi.spyOn(apiClient, 'post');
    renderPage();

    await userEvent.setup().click(screen.getByRole('button', { name: 'Create account' }));

    expect(await screen.findByText('Enter your email address.')).toBeInTheDocument();
    expect(screen.getByText('Enter a display name.')).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });

  it('posts the values and shows the check-your-email panel when the answer is 202', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ status: 202 });
    renderPage();

    await fillAndSubmit();

    expect(await screen.findByRole('heading', { name: 'Check your email' })).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/api/v1/auth/register', {
      email: 'bob@example.com',
      displayName: 'Bob',
      handle: 'bob_1',
      password: 'a-long-password',
    });
  });

  it('shows the taken-handle message next to the handle when the server answers HANDLE_TAKEN', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(new ApiError(409, 'HANDLE_TAKEN', 'That handle is already taken.'));
    renderPage();

    await fillAndSubmit();

    expect(await screen.findByText('That handle is already taken.')).toBeInTheDocument();
    expect(screen.getByLabelText('Handle')).toHaveAttribute('aria-invalid', 'true');
    await waitFor(() => expect(screen.getByLabelText('Handle')).toHaveFocus());
  });

  it('shows the field list of the server next to the fields when the answer is VALIDATION_FAILED', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(400, 'VALIDATION_FAILED', 'Please check the highlighted fields.', [
        { field: 'email', message: 'must not be blank' },
      ]),
    );
    renderPage();

    await fillAndSubmit();

    expect(await screen.findByText('must not be blank')).toBeInTheDocument();
  });

  it('shows a message above the form when the server answers RATE_LIMITED', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(new ApiError(429, 'RATE_LIMITED', 'Too many requests.'));
    renderPage();

    await fillAndSubmit();

    expect(await screen.findByRole('alert')).toHaveTextContent('Too many requests.');
  });

  it('shows that registration is closed instead of the form when the site settings close it', async () => {
    mockReads({ ...openSite, registrationOpen: false });
    renderPage();

    expect(await screen.findByRole('status')).toHaveTextContent('Registration is closed');
    expect(screen.queryByLabelText('Email')).toBeNull();
    expect(screen.queryByRole('button', { name: 'Create account' })).toBeNull();
    expect(screen.getByRole('link', { name: 'Go to log in' })).toHaveAttribute('href', '/login');
  });

  it('shows that registration is closed when the server answers REGISTRATION_CLOSED', async () => {
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(403, 'REGISTRATION_CLOSED', 'Registration is closed at the moment.'),
    );
    renderPage();

    await fillAndSubmit();

    expect(await screen.findByRole('status')).toHaveTextContent('Registration is closed');
    expect(screen.queryByLabelText('Email')).toBeNull();
  });

  it('sends the honeypot value when a bot fills it', async () => {
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ status: 202 });
    renderPage();
    screen.getByTestId('honeypot').querySelector('input')!.value = 'http://spam.example';

    await fillAndSubmit();

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith(
        '/api/v1/auth/register',
        expect.objectContaining({ website: 'http://spam.example' }),
      ),
    );
  });
});
