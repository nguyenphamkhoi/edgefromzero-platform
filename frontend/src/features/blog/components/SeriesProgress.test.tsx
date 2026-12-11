import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import type { ReactNode } from 'react';
import { apiClient } from '../../../shared/api/client';
import { useAuthStore, type AuthUser } from '../../../shared/auth/authStore';
import type { PublicLesson, PublicSeries, ReadingProgressPage } from '../types';
import { LessonProgressSlot, SeriesProgressSummarySlot } from './SeriesProgress';

const member: AuthUser = { id: 'u1', handle: 'ada', displayName: 'Ada', roles: ['MEMBER'], perms: [], mfa: false };

function lesson(position: number, slug: string): PublicLesson {
  return {
    position,
    slug,
    title: slug,
    displayTitle: slug,
    kind: 'article',
    excerpt: 'E',
    publishedAt: '2026-12-01T10:00:00Z',
    readingMinutes: 1,
  };
}

const series: PublicSeries = {
  slug: 'risk-basics',
  title: 'Risk basics',
  description: '',
  status: 'ongoing',
  lessons: [lesson(1, 'stops'), lesson(2, 'sizing'), lesson(3, 'exits')],
};

const progress: ReadingProgressPage = {
  items: [
    { postId: 'p2', postSlug: 'sizing', readAt: '2026-12-10T10:00:00Z' },
    { postId: 'p1', postSlug: 'stops', readAt: '2026-12-09T10:00:00Z' },
  ],
  page: 0,
  size: 100,
  total: 2,
};

function renderSlots() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const wrap = (children: ReactNode) => <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>;
  return render(
    wrap(
      <>
        <SeriesProgressSummarySlot series={series} />
        <ul>
          {series.lessons.map((item) => (
            <li key={item.slug} data-testid={`lesson-${item.slug}`}>
              <LessonProgressSlot lesson={item} seriesSlug={series.slug} />
            </li>
          ))}
        </ul>
      </>,
    ),
  );
}

afterEach(() => {
  vi.restoreAllMocks();
  useAuthStore.setState({ user: null });
});

describe('SeriesProgress', () => {
  it('shows a check mark per read lesson and "n of m read" from one call when a member is signed in', async () => {
    useAuthStore.setState({ user: member });
    const get = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: progress });

    renderSlots();

    expect(await screen.findByText('2 of 3 read')).toBeInTheDocument();
    expect(screen.getByTestId('lesson-stops')).toHaveTextContent('Read');
    expect(screen.getByTestId('lesson-sizing')).toHaveTextContent('Read');
    expect(screen.getByTestId('lesson-exits')).toBeEmptyDOMElement();
    expect(get).toHaveBeenCalledTimes(1);
    expect(get).toHaveBeenCalledWith('/api/v1/me/reading-progress', {
      params: { seriesSlug: 'risk-basics', size: 100 },
    });
  });

  it('renders nothing and asks nothing when the visitor is a guest', async () => {
    const get = vi.spyOn(apiClient, 'get');

    const { container } = renderSlots();
    await new Promise((resolve) => setTimeout(resolve, 20));

    expect(get).not.toHaveBeenCalled();
    expect(screen.queryByText(/of 3 read/)).toBeNull();
    expect(container.querySelectorAll('li:not(:empty)')).toHaveLength(0);
  });
});
