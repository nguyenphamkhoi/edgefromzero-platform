import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { RouterProvider, createMemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useAuthStore } from '../../../../shared/auth/authStore';
import type { EmailTemplatePreview, EmailTemplateView } from '../types';
import { EmailTemplateEditorPage } from './EmailTemplateEditorPage';

const admin = { id: 'u1', handle: 'ada', displayName: 'Ada', roles: ['ADMIN'], perms: ['TEMPLATE_EDIT'], mfa: true };

const verify: EmailTemplateView = {
  code: 'VERIFY_EMAIL',
  subject: 'Verify your email',
  bodyHtml: '<p>Hello</p>',
  bodyText: 'Hello',
  variables: ['displayName', 'link'],
  version: 4,
};

const rendered: EmailTemplatePreview = {
  subject: 'Verify your email, Alex',
  html: '<p>Hello Alex</p>',
  text: 'Hello Alex\nhttps://example.test/example',
};

function renderEditor() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  // A data router, because the unsaved-change guard uses `useBlocker`.
  const router = createMemoryRouter(
    [
      { path: '/admin/email-templates/:code', element: <EmailTemplateEditorPage /> },
      { path: '/admin/email-templates', element: <div>template list</div> },
    ],
    { initialEntries: ['/admin/email-templates/VERIFY_EMAIL'] },
  );
  render(
    <QueryClientProvider client={queryClient}>
      <RouterProvider router={router} />
    </QueryClientProvider>,
  );
}

beforeEach(() => useAuthStore.setState({ user: admin }));
afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ accessToken: null, user: null });
});

describe('EmailTemplateEditorPage', () => {
  it('puts the placeholder at the caret of the last focused field when Insert is pressed', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: verify });
    const user = userEvent.setup();
    renderEditor();

    const html = await screen.findByLabelText<HTMLTextAreaElement>('HTML body');
    await user.click(html);
    html.setSelectionRange(3, 3);
    await user.click(screen.getByRole('button', { name: 'Insert displayName' }));

    expect(html).toHaveValue('<p>[[${displayName}]]Hello</p>');
    expect(html).toHaveFocus();
    expect(html.selectionStart).toBe(3 + '[[${displayName}]]'.length);
  });

  it('inserts into the subject when the subject had focus last', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: verify });
    const user = userEvent.setup();
    renderEditor();

    const subject = await screen.findByLabelText<HTMLInputElement>('Subject');
    await user.click(subject);
    subject.setSelectionRange(subject.value.length, subject.value.length);
    await user.click(screen.getByRole('button', { name: 'Insert displayName' }));

    expect(subject).toHaveValue('Verify your email[[${displayName}]]');
    expect(screen.getByLabelText('HTML body')).toHaveValue('<p>Hello</p>');
  });

  it('shows the HTML in a sandboxed frame and the text when Preview answers', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: verify });
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: rendered });
    const user = userEvent.setup();
    renderEditor();

    await user.type(await screen.findByLabelText('Text body'), '!');
    await user.click(screen.getByRole('button', { name: 'Preview' }));

    const frame = await screen.findByTitle('HTML preview');
    expect(frame.getAttribute('sandbox')).toBe('');
    expect(frame.getAttribute('srcdoc')).toBe('<p>Hello Alex</p>');
    expect(screen.getByLabelText('Text preview')).toHaveTextContent('Hello Alex');
    expect(screen.getByTestId('preview-subject')).toHaveTextContent('Verify your email, Alex');
    expect(post).toHaveBeenCalledWith('/api/v1/admin/email-templates/VERIFY_EMAIL/preview', {
      subject: 'Verify your email',
      bodyHtml: '<p>Hello</p>',
      bodyText: 'Hello!',
    });
  });

  it('shows the server detail inline when the save answers TEMPLATE_INVALID', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: verify });
    const put = vi
      .spyOn(apiClient, 'put')
      .mockRejectedValue(
        new ApiError(400, 'TEMPLATE_INVALID', errorMessage('TEMPLATE_INVALID'), [], undefined, 'th:utext on link'),
      );
    const user = userEvent.setup();
    renderEditor();

    await user.type(await screen.findByLabelText('HTML body'), '<b th:utext="${link}"></b>');
    await user.click(screen.getByRole('button', { name: 'Save' }));

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent(errorMessage('TEMPLATE_INVALID'));
    expect(alert).toHaveTextContent('th:utext on link');
    expect(put).toHaveBeenCalledWith(
      '/api/v1/admin/email-templates/VERIFY_EMAIL',
      expect.objectContaining({ version: 4 }),
    );
  });

  it('shows the server detail inline when the preview answers TEMPLATE_INVALID', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: verify });
    vi.spyOn(apiClient, 'post').mockRejectedValue(
      new ApiError(400, 'TEMPLATE_INVALID', errorMessage('TEMPLATE_INVALID'), [], undefined, 'undeclared variable x'),
    );
    const user = userEvent.setup();
    renderEditor();

    await screen.findByLabelText('HTML body');
    await user.click(screen.getByRole('button', { name: 'Preview' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('undeclared variable x');
    expect(screen.queryByTitle('HTML preview')).toBeNull();
  });

  it('explains the conflict and loads the latest version when another save came first', async () => {
    const get = vi
      .spyOn(apiClient, 'get')
      .mockResolvedValueOnce({ data: verify })
      .mockResolvedValue({ data: { ...verify, subject: 'Their subject', version: 5 } });
    vi.spyOn(apiClient, 'put').mockRejectedValue(
      new ApiError(
        409,
        'TEMPLATE_VERSION_CONFLICT',
        errorMessage('TEMPLATE_VERSION_CONFLICT'),
        [],
        undefined,
        'The template changed since you read it.',
      ),
    );
    const user = userEvent.setup();
    renderEditor();

    await user.type(await screen.findByLabelText('Subject'), '!');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Someone saved this template after you opened it.');
    expect(alert).toHaveTextContent('The template changed since you read it.');
    await user.click(screen.getByRole('button', { name: 'Load the latest version' }));

    await waitFor(() => expect(screen.getByLabelText('Subject')).toHaveValue('Their subject'));
    expect(get).toHaveBeenCalledTimes(2);
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('shows the field message and sends nothing when the subject is blank', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: verify });
    const put = vi.spyOn(apiClient, 'put');
    const user = userEvent.setup();
    renderEditor();

    await user.clear(await screen.findByLabelText('Subject'));
    await user.click(screen.getByRole('button', { name: 'Save' }));

    expect(await screen.findByText('Enter a subject.')).toBeInTheDocument();
    expect(put).not.toHaveBeenCalled();
  });

  it('asks before leaving when the form has unsaved changes', async () => {
    vi.spyOn(apiClient, 'get').mockResolvedValue({ data: verify });
    const user = userEvent.setup();
    renderEditor();

    await user.type(await screen.findByLabelText('Text body'), '!');
    await user.click(screen.getByRole('link', { name: 'Back to email templates' }));

    expect(await screen.findByText('Leave without saving?')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Leave' }));
    expect(await screen.findByText('template list')).toBeInTheDocument();
  });

  it('shows the warning instead of the form when the member lacks TEMPLATE_EDIT', () => {
    useAuthStore.setState({ user: { ...admin, perms: ['SITE_SETTINGS'] } });
    const get = vi.spyOn(apiClient, 'get');

    renderEditor();

    expect(screen.getByText('You may not edit the email templates.')).toBeInTheDocument();
    expect(get).not.toHaveBeenCalled();
  });
});
