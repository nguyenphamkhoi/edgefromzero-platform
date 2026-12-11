import { fireEvent, render, screen, waitFor } from '@testing-library/react';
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

  it('offers no image tool when no uploader is given', () => {
    render(<RichTextEditor value="" onChange={() => {}} variant="post" label="Body" />);

    expect(screen.queryByRole('button', { name: 'Image' })).toBeNull();
    expect(screen.queryByLabelText('Image file')).toBeNull();
  });

  it('uploads a picked image, inserts it and asks for its alt text when an uploader is given', async () => {
    const onChange = vi.fn();
    const uploadImage = vi.fn((_file: File, onProgress: (percent: number) => void) => {
      onProgress(50);
      return Promise.resolve({ url: '/media/content/2026/a.png' });
    });
    const user = userEvent.setup();
    render(
      <RichTextEditor value="<p>Intro</p>" onChange={onChange} variant="post" label="Body" uploadImage={uploadImage} />,
    );
    expect(screen.getByText(/Images are public/)).toBeInTheDocument();

    await user.upload(screen.getByLabelText('Image file'), new File(['png'], 'a.png', { type: 'image/png' }));

    await waitFor(() => expect(uploadImage).toHaveBeenCalledTimes(1));
    await waitFor(() =>
      expect(onChange).toHaveBeenLastCalledWith(expect.stringContaining('/media/content/2026/a.png')),
    );
    expect(onChange.mock.lastCall?.[0]).not.toContain('alt=');
    await user.type(await screen.findByLabelText('Alt text'), 'A price chart');
    await user.click(screen.getByRole('button', { name: 'Save' }));

    await waitFor(() => expect(onChange).toHaveBeenLastCalledWith(expect.stringContaining('alt="A price chart"')));
  });

  it('refuses a file that is not PNG or JPEG before sending it', async () => {
    const uploadImage = vi.fn();
    render(<RichTextEditor value="" onChange={() => {}} variant="post" label="Body" uploadImage={uploadImage} />);

    fireEvent.change(screen.getByLabelText('Image file'), {
      target: { files: [new File(['gif'], 'a.gif', { type: 'image/gif' })] },
    });

    expect(await screen.findByRole('alert')).toHaveTextContent('Only PNG and JPEG images can be uploaded.');
    expect(uploadImage).not.toHaveBeenCalled();
  });

  it('shows the server message when the upload is refused', async () => {
    const uploadImage = vi.fn().mockRejectedValue(new Error('You have used all your storage space.'));
    render(<RichTextEditor value="" onChange={() => {}} variant="post" label="Body" uploadImage={uploadImage} />);

    fireEvent.change(screen.getByLabelText('Image file'), {
      target: { files: [new File(['png'], 'a.png', { type: 'image/png' })] },
    });

    expect(await screen.findByRole('alert')).toHaveTextContent('You have used all your storage space.');
  });
});
