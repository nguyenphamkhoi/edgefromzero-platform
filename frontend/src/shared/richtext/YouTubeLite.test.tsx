import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { YouTubeLite } from './YouTubeLite';

describe('YouTubeLite', () => {
  it('shows only the thumbnail and a play button when nobody has clicked yet', () => {
    const { container } = render(<YouTubeLite id="dQw4w9WgXcQ" />);

    expect(container.querySelector('iframe')).toBeNull();
    expect(container.querySelector('img')).toHaveAttribute('src', 'https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg');
    expect(screen.getByRole('button', { name: 'Play video: YouTube video' })).toBeInTheDocument();
  });

  it('creates the youtube-nocookie iframe when the play button is clicked', async () => {
    const { container } = render(<YouTubeLite id="dQw4w9WgXcQ" title="Lesson 1" />);

    await userEvent.setup().click(screen.getByRole('button', { name: 'Play video: Lesson 1' }));

    const iframe = container.querySelector('iframe');
    expect(iframe).toHaveAttribute('src', 'https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ?autoplay=1');
    expect(iframe).toHaveAttribute('title', 'Lesson 1');
    expect(screen.queryByRole('button')).toBeNull();
  });
});
