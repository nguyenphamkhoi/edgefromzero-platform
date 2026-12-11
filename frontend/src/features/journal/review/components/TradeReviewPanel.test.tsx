import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { apiClient } from '../../../../shared/api/client';
import { errorMessage } from '../../../../shared/api/errorMessages';
import type { TradeImage } from '../../images/types';
import type { Mistake } from '../../mistakes/types';
import type { TradeReview } from '../types';
import { TradeReviewPanel } from './TradeReviewPanel';

const active: Mistake[] = [
  {
    id: 'm1',
    group: 'EXECUTION',
    name: 'Moved stop-loss',
    isDefault: true,
    retired: false,
    mergedIntoId: null,
    tradeCount: 1,
  },
  {
    id: 'm2',
    group: 'PSYCHOLOGY',
    name: 'FOMO entry',
    isDefault: true,
    retired: false,
    mergedIntoId: null,
    tradeCount: 0,
  },
];

const empty: TradeReview = {
  planFollowed: null,
  mistakes: [],
  emotionsAfter: [],
  emotionAfterIntensity: null,
  wentWell: null,
  lesson: null,
  lessonPostId: null,
  lessonPost: null,
  lessonPostUnavailable: false,
  reviewedAt: null,
};

const reviewed: TradeReview = {
  planFollowed: 'PARTLY',
  mistakes: [{ mistakeId: 'm1', group: 'EXECUTION', name: 'Moved stop-loss', costR: '0.5', retired: false }],
  emotionsAfter: ['CALM'],
  emotionAfterIntensity: 2,
  wentWell: 'Waited for the close',
  lesson: 'Leave the stop alone',
  lessonPostId: 'p1',
  lessonPost: { id: 'p1', slug: 'keep-the-stop', title: 'Keep the stop' },
  lessonPostUnavailable: false,
  reviewedAt: '2026-03-02T12:00:00Z',
};

function image(id: string, stage: TradeImage['stage'], caption: string): TradeImage {
  return {
    id,
    tradeId: 't1',
    stage,
    kind: 'FILE',
    contentPath: `/api/v1/journal/images/${id}/content`,
    externalUrl: null,
    width: 40,
    height: 30,
    bytes: 2048,
    caption,
    createdAt: '2026-03-02T09:00:00Z',
  };
}

function renderPanel(review: TradeReview, images: TradeImage[] = []) {
  const get = vi.spyOn(apiClient, 'get').mockImplementation((url: string) => {
    if (url === '/api/v1/journal/trades/t1/review') return Promise.resolve({ data: review });
    if (url === '/api/v1/journal/trades/t1/images') return Promise.resolve({ data: images });
    if (url.endsWith('/content')) return Promise.resolve({ data: new Blob(['png'], { type: 'image/png' }) });
    if (url === '/api/v1/me') return Promise.resolve({ data: { timeZone: 'UTC' } });
    if (url === '/api/v1/public/search') {
      return Promise.resolve({
        data: {
          q: 'stop',
          posts: {
            items: [
              {
                slug: 'keep-the-stop',
                displayTitle: 'Keep the stop',
                kind: 'article',
                excerpt: 'Why the stop stays',
                publishedAt: '2026-01-01T00:00:00Z',
                snippet: [],
              },
            ],
            total: 1,
          },
          threads: null,
        },
      });
    }
    if (url === '/api/v1/public/posts/keep-the-stop') {
      return Promise.resolve({ data: { id: 'p1', slug: 'keep-the-stop', title: 'Keep the stop' } });
    }
    return Promise.resolve({ data: active });
  });
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const view = render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <TradeReviewPanel tradeId="t1" />
      </MemoryRouter>
    </QueryClientProvider>,
  );
  return { get, ...view };
}

beforeEach(() => {
  URL.createObjectURL = vi.fn(() => 'blob:screenshot');
  URL.revokeObjectURL = vi.fn();
});

afterEach(() => vi.restoreAllMocks());

describe('TradeReviewPanel', () => {
  it('shows the stored review with its mistakes, emotions and linked lesson when the trade has one', async () => {
    renderPanel(reviewed);

    const followed = await screen.findByRole('radiogroup', { name: 'Did you follow the plan?' });
    expect(within(followed).getByRole('radio', { name: 'Partly' })).toBeChecked();
    expect(screen.getByRole('checkbox', { name: 'Moved stop-loss' })).toBeChecked();
    expect(screen.getByLabelText('Cost in R of Moved stop-loss')).toHaveValue('0.5');
    expect(screen.getByRole('button', { name: 'Calm' })).toHaveAttribute('aria-pressed', 'true');
    expect(screen.getByLabelText('What went well')).toHaveValue('Waited for the close');
    expect(screen.getByRole('link', { name: 'Keep the stop' })).toHaveAttribute('href', '/posts/keep-the-stop/');
    expect(screen.getByText(/Reviewed on/)).toBeInTheDocument();
  });

  it('sends the whole review with the mistakes and a 4-decimal cost when the member saves', async () => {
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: reviewed });
    const user = userEvent.setup();
    renderPanel(empty);

    await user.click(
      within(await screen.findByRole('radiogroup', { name: 'Did you follow the plan?' })).getByText('No'),
    );
    await user.click(screen.getByRole('checkbox', { name: 'Moved stop-loss' }));
    await user.type(screen.getByLabelText('Cost in R of Moved stop-loss'), '1.2345');
    await user.click(screen.getByRole('button', { name: 'Frustrated' }));
    await user.click(within(screen.getByRole('radiogroup', { name: 'Intensity' })).getByText('4'));
    await user.type(screen.getByLabelText('Lesson'), '  Smaller size  ');
    await user.click(screen.getByRole('button', { name: 'Save review' }));

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith('/api/v1/journal/trades/t1/review', {
        planFollowed: 'NO',
        mistakes: [{ mistakeId: 'm1', costR: '1.2345' }],
        emotionsAfter: ['FRUSTRATED'],
        emotionAfterIntensity: 4,
        wentWell: null,
        lesson: 'Smaller size',
        lessonPostId: null,
      }),
    );
    expect(await screen.findByText('Review saved.')).toBeInTheDocument();
  });

  it('sends nothing when the plan answer is missing or a cost has 5 decimals', async () => {
    const put = vi.spyOn(apiClient, 'put');
    const user = userEvent.setup();
    renderPanel(empty);

    await user.click(await screen.findByRole('checkbox', { name: 'FOMO entry' }));
    await user.type(screen.getByLabelText('Cost in R of FOMO entry'), '1.23456');
    await user.click(screen.getByRole('button', { name: 'Save review' }));

    expect(await screen.findByText('Choose whether you followed the plan.')).toBeInTheDocument();
    expect(screen.getByText('Enter 0 to 100 R with at most 4 decimals, or leave it empty.')).toBeInTheDocument();
    expect(put).not.toHaveBeenCalled();
  });

  it('stores the chosen post id when the member picks a lesson from the search', async () => {
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: reviewed });
    const user = userEvent.setup();
    const { get } = renderPanel(empty);

    await user.click(
      within(await screen.findByRole('radiogroup', { name: 'Did you follow the plan?' })).getByText('Yes'),
    );
    await user.type(screen.getByLabelText('Search published posts'), 'stop{Enter}');
    await user.click(await screen.findByRole('button', { name: 'Use “Keep the stop” as the lesson' }));
    expect(await screen.findByRole('link', { name: 'Keep the stop' })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Save review' }));

    expect(get).toHaveBeenCalledWith('/api/v1/public/search', {
      params: { q: 'stop', scope: 'posts', page: 0, size: 8 },
    });
    await waitFor(() =>
      expect(put).toHaveBeenCalledWith(
        '/api/v1/journal/trades/t1/review',
        expect.objectContaining({ planFollowed: 'YES', lessonPostId: 'p1' }),
      ),
    );
  });

  it('says the lesson post is no longer published and keeps its id until it is removed', async () => {
    const unavailable: TradeReview = { ...reviewed, lessonPost: null, lessonPostUnavailable: true };
    const put = vi.spyOn(apiClient, 'put').mockResolvedValue({ data: unavailable });
    const user = userEvent.setup();
    renderPanel(unavailable);

    expect(await screen.findByText('The linked lesson post is no longer published.')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Save review' }));
    await waitFor(() =>
      expect(put).toHaveBeenLastCalledWith(
        '/api/v1/journal/trades/t1/review',
        expect.objectContaining({ lessonPostId: 'p1' }),
      ),
    );

    await user.click(screen.getByRole('button', { name: 'Remove link' }));
    await user.click(screen.getByRole('button', { name: 'Save review' }));
    await waitFor(() =>
      expect(put).toHaveBeenLastCalledWith(
        '/api/v1/journal/trades/t1/review',
        expect.objectContaining({ lessonPostId: null }),
      ),
    );
  });

  it('shows the entry and exit screenshots side by side, with a picker when a stage has more', async () => {
    const user = userEvent.setup();
    renderPanel(empty, [
      image('e1', 'AT_ENTRY', 'First entry'),
      image('e2', 'AT_ENTRY', 'Second entry'),
      image('x1', 'AT_EXIT', 'The exit'),
      image('b1', 'BEFORE_ENTRY', 'Before'),
    ]);

    const section = await screen.findByRole('region', { name: 'Entry and exit screenshots' });
    expect(section).toHaveStyle({ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))' });
    const sides = within(section).getAllByRole('figure');
    expect(sides.map((side) => side.getAttribute('aria-label'))).toEqual(['At entry', 'At exit']);
    const [entry, exit] = sides as [HTMLElement, HTMLElement];
    expect(await within(entry).findByRole('img', { name: 'First entry' })).toHaveAttribute('src', 'blob:screenshot');
    expect(await within(exit).findByRole('img', { name: 'The exit' })).toBeInTheDocument();
    expect(within(section).queryByRole('img', { name: 'Before' })).not.toBeInTheDocument();

    await user.click(within(within(entry).getByRole('radiogroup', { name: 'At entry screenshot' })).getByText('2'));
    expect(await within(entry).findByRole('img', { name: 'Second entry' })).toBeInTheDocument();
  });

  it('shows the server refusal when a retired mistake cannot be added', async () => {
    vi.spyOn(apiClient, 'put').mockRejectedValue(new ApiError(409, 'MISTAKE_RETIRED', errorMessage('MISTAKE_RETIRED')));
    const user = userEvent.setup();
    renderPanel(reviewed);

    await user.click(await screen.findByRole('button', { name: 'Save review' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(errorMessage('MISTAKE_RETIRED'));
  });
});
