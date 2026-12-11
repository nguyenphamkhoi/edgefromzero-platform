import { render } from '@testing-library/react';
import { LessonProgressSlot, SeriesProgressSummarySlot } from './SeriesProgress';

describe('SeriesProgress slots', () => {
  it('render nothing until reading progress fills them', () => {
    const lesson = {
      position: 1,
      slug: 's',
      title: 'S',
      displayTitle: 'S',
      kind: 'article' as const,
      excerpt: 'E',
      publishedAt: '2026-12-01T10:00:00Z',
      readingMinutes: 1,
    };
    const { container } = render(
      <>
        <LessonProgressSlot lesson={lesson} />
        <SeriesProgressSummarySlot
          series={{ slug: 's', title: 'S', description: '', status: 'ongoing', lessons: [lesson] }}
        />
      </>,
    );

    expect(container).toBeEmptyDOMElement();
  });
});
