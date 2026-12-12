import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore } from '../../../../shared/auth/authStore';
import { member } from '../../testData';
import { ReportButton } from './ReportButton';
import { REPORT_THANKS } from './ReportDialog';

function renderButton(ownerId: string | null = 'u2') {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <ReportButton targetType="REPLY" targetId="r3" ownerId={ownerId} title="Report reply #3" />
    </QueryClientProvider>,
  );
}

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ user: null });
});

describe('ReportButton', () => {
  it('shows nothing when the reader is a guest, unverified or the owner', () => {
    const { unmount } = renderButton();
    expect(screen.queryByRole('button', { name: 'Report' })).not.toBeInTheDocument();
    unmount();

    useAuthStore.setState({ user: member([]) });
    const second = renderButton();
    expect(screen.queryByRole('button', { name: 'Report' })).not.toBeInTheDocument();
    second.unmount();

    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE'], 'u2') });
    renderButton('u2');
    expect(screen.queryByRole('button', { name: 'Report' })).not.toBeInTheDocument();
  });

  it('files the report and thanks the member when a reason is chosen', async () => {
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { id: 'rep1' } });
    renderButton();

    await userEvent.click(screen.getByRole('button', { name: 'Report' }));
    const dialog = await screen.findByRole('dialog', { name: 'Report reply #3' });
    expect(screen.getByRole('radiogroup', { name: 'Reason' })).toBeInTheDocument();
    await userEvent.click(screen.getByRole('radio', { name: 'Spam' }));
    await userEvent.click(screen.getByRole('button', { name: 'Send report' }));

    expect(await screen.findByText(REPORT_THANKS)).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/api/v1/forum/reports', {
      targetType: 'REPLY',
      targetId: 'r3',
      reason: 'SPAM',
      text: undefined,
    });
    expect(dialog).toBeInTheDocument();
  });

  it('asks for details and sends nothing when the reason is Other without text', async () => {
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
    const post = vi.spyOn(apiClient, 'post');
    renderButton();

    await userEvent.click(screen.getByRole('button', { name: 'Report' }));
    await userEvent.click(await screen.findByRole('radio', { name: 'Other' }));
    await userEvent.click(screen.getByRole('button', { name: 'Send report' }));

    expect(await screen.findByText('Say what is wrong when the reason is "Other".')).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();

    await userEvent.type(screen.getByLabelText('Details (required for Other)'), '  Copies my post word for word ');
    await userEvent.click(screen.getByRole('button', { name: 'Send report' }));
    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/api/v1/forum/reports', {
        targetType: 'REPLY',
        targetId: 'r3',
        reason: 'OTHER',
        text: 'Copies my post word for word',
      }),
    );
  });

  it('shows the error when the member already reported the target', async () => {
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(409, 'REPORT_ALREADY_OPEN', errorMessage('REPORT_ALREADY_OPEN')),
    );
    renderButton();

    await userEvent.click(screen.getByRole('button', { name: 'Report' }));
    await userEvent.click(await screen.findByRole('radio', { name: 'Abuse' }));
    await userEvent.click(screen.getByRole('button', { name: 'Send report' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(errorMessage('REPORT_ALREADY_OPEN'));
    expect(screen.queryByText(REPORT_THANKS)).not.toBeInTheDocument();
  });

  it('gives the focus back to the Report button when the dialog is closed', async () => {
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
    renderButton();
    const button = screen.getByRole('button', { name: 'Report' });

    await userEvent.click(button);
    await screen.findByRole('dialog', { name: 'Report reply #3' });
    await userEvent.click(screen.getByRole('button', { name: 'Cancel' }));

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(button).toHaveFocus();
  });
});
