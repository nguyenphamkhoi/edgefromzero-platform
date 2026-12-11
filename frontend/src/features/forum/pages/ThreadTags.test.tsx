import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { apiClient } from '../../../shared/api/client';
import { useAuthStore } from '../../../shared/auth/authStore';
import type { RichTextEditorProps } from '../../../shared/richtext/editor/RichTextEditor';
import { member, replyPage, strategy, tag, thread } from '../testData';
import { NewThreadPage } from './NewThreadPage';
import { ThreadPage } from './ThreadPage';

// The TipTap editor has its own tests; here a plain text area stands in for it.
vi.mock('../../../shared/richtext/LazyRichTextEditor', () => ({
  LazyRichTextEditor: ({ value, onChange, label }: RichTextEditorProps) => (
    <textarea aria-label={label} defaultValue={value} onChange={(e) => onChange(e.target.value)} />
  ),
}));

const TAGS = [tag('futures', 'Futures'), tag('psychology', 'Psychology'), tag('risk', 'Risk'), tag('xauusd', 'XAUUSD')];

function renderAt(path: string) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="/forum/new" element={<NewThreadPage />} />
          <Route path="/forum/t/:number/:slug?" element={<ThreadPage />} />
          <Route path="/forum/tag/:slug" element={<div>tag page</div>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

function mockGet(overrides = {}) {
  vi.spyOn(apiClient, 'get').mockImplementation(async (url: string) => {
    if (url === '/api/v1/public/forum/tags') return { data: TAGS };
    if (url === '/api/v1/public/forum/categories') return { data: [strategy] };
    if (url.endsWith('/replies')) return { data: replyPage([]) };
    return { data: thread(overrides) };
  });
}

/** Opens the picker and clicks the option named `name`. */
async function pick(name: string) {
  fireEvent.mouseDown(screen.getByRole('combobox', { name: 'Tags' }));
  const options = await screen.findAllByTitle(name);
  const option = options.at(-1);
  if (!option) throw new Error(`No option ${name}`);
  fireEvent.click(option);
}

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ user: null });
});

describe('TagPicker', () => {
  it('disables a fourth tag with a hint and sends the ids of three when the composer is posted', async () => {
    mockGet();
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE']) });
    const post = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { number: 12, slug: 'gold-in-asia-hours' } });
    renderAt('/forum/new?category=strategy');

    await userEvent.type(await screen.findByLabelText('Title'), 'Gold in Asia hours');
    await userEvent.type(screen.getByLabelText('Post'), '<p>Hello</p>');
    expect(screen.getByText('Optional: up to 3 tags.')).toBeInTheDocument();
    await pick('Futures');
    await pick('Risk');
    await pick('XAUUSD');

    expect(screen.getByText('A thread takes at most 3 tags; remove one to choose another.')).toBeInTheDocument();
    const fourth = screen.getAllByTitle('Psychology').at(-1);
    expect(fourth).toHaveClass('ant-select-item-option-disabled');
    if (fourth) fireEvent.click(fourth);
    await userEvent.click(screen.getByRole('button', { name: 'Post thread' }));

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/api/v1/forum/threads', {
        categoryId: 'c1',
        title: 'Gold in Asia hours',
        bodyHtml: '<p>Hello</p>',
        tagIds: ['t-futures', 't-risk', 't-xauusd'],
      }),
    );
  });

  it('starts with the thread’s tags and sends the new set when the edit dialog is saved', async () => {
    mockGet({ tags: [{ slug: 'risk', name: 'Risk' }] });
    useAuthStore.setState({ user: member(['FORUM_PARTICIPATE', 'FORUM_MODERATE'], 'mod') });
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: thread() });
    vi.spyOn(apiClient, 'post').mockResolvedValue({ data: undefined });
    renderAt('/forum/t/7/position-sizing-rules');

    await userEvent.click(await screen.findByRole('button', { name: 'Edit' }));
    const dialog = await screen.findByRole('dialog', { name: 'Edit thread' });
    expect(await within(dialog).findByText('Risk')).toBeInTheDocument();
    await pick('Futures');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save' }));

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith('/api/v1/forum/threads/7', {
        title: 'Position sizing rules',
        bodyHtml: '<p>How much do you risk?</p>',
        version: 2,
        tagIds: ['t-risk', 't-futures'],
      }),
    );
  });
});

describe('TagChips', () => {
  it('links each tag of the thread to its tag page when the thread has tags', async () => {
    mockGet({ tags: [{ slug: 'risk', name: 'Risk' }] });
    vi.spyOn(apiClient, 'post').mockResolvedValue({ data: undefined });
    renderAt('/forum/t/7/position-sizing-rules');

    const chip = await screen.findByRole('link', { name: 'Risk' });

    expect(chip).toHaveAttribute('href', '/forum/tag/risk');
    await userEvent.click(chip);
    expect(await screen.findByText('tag page')).toBeInTheDocument();
  });
});
