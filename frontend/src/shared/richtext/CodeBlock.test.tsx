import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { CodeBlock } from './CodeBlock';

describe('CodeBlock', () => {
  it('copies the code to the clipboard when the copy button is clicked', async () => {
    const user = userEvent.setup();
    const writeText = vi.spyOn(navigator.clipboard, 'writeText').mockResolvedValue();
    render(<CodeBlock code={'print("hi")\n'} language="python" />);

    await user.click(screen.getByRole('button', { name: 'Copy python code' }));

    expect(writeText).toHaveBeenCalledWith('print("hi")\n');
    expect(await screen.findByText('Copied')).toBeInTheDocument();
    expect(screen.getByText('print("hi")')).toHaveClass('language-python');
  });

  it('says the copy failed when the clipboard refuses', async () => {
    const user = userEvent.setup();
    vi.spyOn(navigator.clipboard, 'writeText').mockRejectedValue(new Error('denied'));
    render(<CodeBlock code="x" />);

    await user.click(screen.getByRole('button', { name: 'Copy code' }));

    expect(await screen.findByText('Copy failed')).toBeInTheDocument();
  });
});
