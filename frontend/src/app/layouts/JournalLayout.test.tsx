import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { useAuthStore } from '../../shared/auth/authStore';
import { JournalLayout } from './JournalLayout';
import { selectedJournalPath } from './journalMenu';

const member = { id: 'u1', handle: 'ada', displayName: 'Ada', roles: ['MEMBER'], perms: ['JOURNAL_USE'], mfa: false };

function renderLayout() {
  return render(
    <MemoryRouter initialEntries={['/journal/accounts']}>
      <Routes>
        <Route path="/journal" element={<JournalLayout />}>
          <Route path="accounts" element={<p>Accounts page</p>} />
        </Route>
      </Routes>
    </MemoryRouter>,
  );
}

afterEach(() => useAuthStore.setState({ accessToken: null, user: null }));

describe('JournalLayout', () => {
  it('shows the menu and the page when the member may use the journal', () => {
    useAuthStore.setState({ user: member });

    renderLayout();

    expect(screen.getByText('Accounts page')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Home' })).toHaveAttribute('href', '/journal');
    expect(screen.getByRole('link', { name: 'Accounts' })).toHaveAttribute('href', '/journal/accounts');
    expect(screen.getByRole('link', { name: 'Instruments' })).toHaveAttribute('href', '/journal/instruments');
    expect(screen.getByRole('link', { name: 'Setups' })).toHaveAttribute('href', '/journal/setups');
    expect(screen.getByRole('link', { name: 'Imports' })).toHaveAttribute('href', '/journal/imports');
    expect(screen.getByRole('link', { name: 'Settings' })).toHaveAttribute('href', '/journal/settings');
  });

  it('asks to verify the email address instead of the page when the member lacks JOURNAL_USE', () => {
    useAuthStore.setState({ user: { ...member, perms: [] } });

    renderLayout();

    expect(screen.queryByText('Accounts page')).toBeNull();
    expect(screen.getByText('The journal needs a verified email address.')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Send the link again' })).toHaveAttribute('href', '/verify-email/resend');
  });
});

describe('selectedJournalPath', () => {
  it('picks the longest matching entry when the path is below a section', () => {
    expect(selectedJournalPath('/journal')).toBe('/journal');
    expect(selectedJournalPath('/journal/accounts')).toBe('/journal/accounts');
    expect(selectedJournalPath('/journal/instruments/x')).toBe('/journal/instruments');
    expect(selectedJournalPath('/journal/accountsx')).toBe('/journal');
  });
});
