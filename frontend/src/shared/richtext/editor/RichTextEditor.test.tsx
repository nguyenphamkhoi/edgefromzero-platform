import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { RichTextEditor } from './RichTextEditor';

afterEach(() => vi.restoreAllMocks());

describe('RichTextEditor', () => {
  it('shows the post tools and loads the given HTML when the variant is post', async () => {
    render(<RichTextEditor value="<p>Hello</p>" onChange={() => {}} variant="post" label="Body" />);

    expect(await screen.findByRole('textbox', { name: 'Body' })).toHaveTextContent('Hello');
    for (const name of ['Bold', 'Heading 2', 'Note callout', 'Table', 'YouTube video', 'Link']) {
      expect(screen.getByRole('button', { name })).toBeInTheDocument();
    }
  });

  it('hides headings, tables, callouts and YouTube when the variant is forum', () => {
    render(<RichTextEditor value="" onChange={() => {}} variant="forum" label="Reply" />);

    expect(screen.getByRole('button', { name: 'Bold' })).toBeInTheDocument();
    for (const name of ['Heading 2', 'Note callout', 'Table', 'YouTube video']) {
      expect(screen.queryByRole('button', { name })).toBeNull();
    }
  });

  it('inserts a YouTube placeholder when a YouTube link is given', async () => {
    const onChange = vi.fn();
    vi.spyOn(window, 'prompt').mockReturnValue('https://youtu.be/dQw4w9WgXcQ');
    render(<RichTextEditor value="<p>Intro</p>" onChange={onChange} variant="post" label="Body" />);

    await userEvent.setup().click(screen.getByRole('button', { name: 'YouTube video' }));

    await waitFor(() =>
      expect(onChange).toHaveBeenLastCalledWith(expect.stringContaining('<div data-youtube-id="dQw4w9WgXcQ"></div>')),
    );
  });

  it('explains the problem when the YouTube link is not one', async () => {
    vi.spyOn(window, 'prompt').mockReturnValue('https://example.com/video');
    render(<RichTextEditor value="" onChange={() => {}} variant="post" label="Body" />);

    await userEvent.setup().click(screen.getByRole('button', { name: 'YouTube video' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('That is not a YouTube link');
  });

  it('refuses a link that is not http, https or mailto', async () => {
    vi.spyOn(window, 'prompt').mockReturnValue('javascript:alert(1)');
    render(<RichTextEditor value="<p>Text</p>" onChange={() => {}} variant="post" label="Body" />);

    await userEvent.setup().click(screen.getByRole('button', { name: 'Link' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('A link must start with https://');
  });
});
