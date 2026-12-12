import type { Editor } from '@tiptap/core';
import { useEffect, useId, useSyncExternalStore } from 'react';
import type { MentionChannel } from './mentions';

interface MentionListProps {
  editor: Editor;
  channel: MentionChannel;
}

/**
 * FRM-05: the ARIA listbox of the `@` autocomplete. Arrow keys move, Enter or Tab picks, Escape closes; the editing
 * area points at the highlighted option (`aria-activedescendant`) while the list is open.
 */
export function MentionList({ editor, channel }: MentionListProps) {
  const { session, active } = useSyncExternalStore(channel.subscribe, channel.snapshot);
  const listId = useId();
  const items = session?.items ?? [];
  const activeId = items.length > 0 ? `${listId}-${Math.min(active, items.length - 1)}` : undefined;

  useEffect(() => {
    if (editor.isDestroyed) return;
    const dom = editor.view.dom;
    if (activeId) {
      dom.setAttribute('aria-controls', listId);
      dom.setAttribute('aria-activedescendant', activeId);
    } else {
      dom.removeAttribute('aria-controls');
      dom.removeAttribute('aria-activedescendant');
    }
  }, [editor, listId, activeId]);

  if (!session || !activeId) return null;
  const rect = session.rect;
  const placed = rect !== null && (rect.bottom > 0 || rect.left > 0);
  return (
    <ul
      id={listId}
      role="listbox"
      aria-label="Members to mention"
      style={{
        ...(placed ? { position: 'fixed', top: rect.bottom + 4, left: rect.left, zIndex: 1050 } : {}),
        listStyle: 'none',
        margin: 0,
        padding: 4,
        minWidth: 220,
        background: '#fff',
        border: '1px solid #d9d9d9',
        borderRadius: 6,
        boxShadow: '0 6px 16px rgba(0, 0, 0, 0.12)',
      }}
    >
      {items.map((item, index) => {
        const id = `${listId}-${index}`;
        return (
          <li
            key={item.handle}
            id={id}
            role="option"
            aria-selected={id === activeId}
            onMouseDown={(event) => event.preventDefault()}
            onClick={() => session.select(item.handle)}
            style={{
              padding: '4px 8px',
              borderRadius: 4,
              cursor: 'pointer',
              background: id === activeId ? '#e6f4ff' : undefined,
            }}
          >
            <strong>@{item.handle}</strong> <span style={{ color: '#595959' }}>{item.displayName}</span>
          </li>
        );
      })}
    </ul>
  );
}
