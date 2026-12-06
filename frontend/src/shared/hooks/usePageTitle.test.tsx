import { renderHook } from '@testing-library/react';
import { usePageTitle } from './usePageTitle';

describe('usePageTitle', () => {
  it('sets the document title with the site suffix when it mounts', () => {
    renderHook(() => usePageTitle('Home'));

    expect(document.title).toBe('Home · EdgeFromZero');
  });

  it('updates the document title when the title changes', () => {
    const { rerender } = renderHook(({ title }) => usePageTitle(title), { initialProps: { title: 'One' } });

    rerender({ title: 'Two' });

    expect(document.title).toBe('Two · EdgeFromZero');
  });
});
