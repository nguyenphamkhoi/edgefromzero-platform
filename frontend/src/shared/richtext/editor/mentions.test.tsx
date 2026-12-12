import type { Editor, TiptapEditorHTMLElement } from '@tiptap/core';
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { RichTextEditor } from './RichTextEditor';
import { MentionChannel, type MentionCandidate } from './mentions';

const MEMBERS: MentionCandidate[] = [
  { handle: 'ada_l', displayName: 'Ada Lovelace', avatarUrl: null },
  { handle: 'adam', displayName: 'Adam' },
];

function setup(source = vi.fn(async () => MEMBERS)) {
  const onChange = vi.fn();
  render(<RichTextEditor value="" onChange={onChange} variant="forum" label="Reply" suggestMembers={source} />);
  const dom = screen.getByRole('textbox', { name: 'Reply' }) as TiptapEditorHTMLElement;
  const editor = dom.editor as Editor;
  const type = (text: string) => act(() => void editor.commands.insertContent(text));
  return { source, onChange, dom, editor, type };
}

describe('mentionSuggestion', () => {
  it('opens the member list with the matching handles when @ and two characters are typed', async () => {
    const { source, dom, type } = setup();

    await type('Hi @ad');

    const list = await screen.findByRole('listbox', { name: 'Members to mention' });
    expect(source).toHaveBeenCalledWith('ad');
    expect(screen.getAllByRole('option').map((option) => option.textContent)).toEqual([
      '@ada_l Ada Lovelace',
      '@adam Adam',
    ]);
    expect(screen.getByRole('option', { name: /ada_l/ })).toHaveAttribute('aria-selected', 'true');
    expect(dom).toHaveAttribute('aria-controls', list.id);
  });

  it('sends no request when only one character follows the @', async () => {
    const { source, type } = setup();

    await type('Hi @a');
    await new Promise((resolve) => setTimeout(resolve, 400));

    expect(source).not.toHaveBeenCalled();
    expect(screen.queryByRole('listbox')).toBeNull();
  });

  it('inserts the handle chosen with the arrow keys and Enter when the list is open', async () => {
    const { dom, onChange, type } = setup();
    await type('Hi @ad');
    await screen.findByRole('listbox');

    fireEvent.keyDown(dom, { key: 'ArrowDown' });
    await waitFor(() => expect(screen.getByRole('option', { name: /adam/ })).toHaveAttribute('aria-selected', 'true'));
    fireEvent.keyDown(dom, { key: 'Enter' });

    await waitFor(() => expect(screen.queryByRole('listbox')).toBeNull());
    expect(onChange).toHaveBeenLastCalledWith('<p>Hi @adam </p>');
  });

  it('closes the list without inserting when Escape is pressed', async () => {
    const { dom, editor, type } = setup();
    await type('Hi @ad');
    await screen.findByRole('listbox');

    fireEvent.keyDown(dom, { key: 'Escape' });

    await waitFor(() => expect(screen.queryByRole('listbox')).toBeNull());
    expect(editor.getHTML()).toBe('<p>Hi @ad</p>');
    expect(dom).not.toHaveAttribute('aria-activedescendant');
  });

  it('wraps the highlight around and leaves keys alone when no list is open', () => {
    const channel = new MentionChannel();
    const select = vi.fn();
    expect(channel.keyDown('ArrowDown')).toBe(false);

    channel.show({ items: MEMBERS, rect: null, select });
    channel.keyDown('ArrowUp');

    expect(channel.snapshot().active).toBe(1);
    expect(channel.keyDown('Tab')).toBe(true);
    expect(select).toHaveBeenCalledWith('adam');
  });

  it('offers no list when the editor has no member source', async () => {
    render(<RichTextEditor value="" onChange={() => {}} variant="forum" label="Reply" />);
    const editor = (screen.getByRole('textbox', { name: 'Reply' }) as TiptapEditorHTMLElement).editor as Editor;

    await act(() => void editor.commands.insertContent('Hi @ada'));
    await new Promise((resolve) => setTimeout(resolve, 300));

    expect(screen.queryByRole('listbox')).toBeNull();
  });
});
