import { Button, Input, Space, Typography } from 'antd';
import { useEffect, useId, useRef, useState, type KeyboardEvent } from 'react';
import { moveItem } from '../schemas';

/** Which control of a row takes the focus after a change, so keyboard users keep their place. */
type FocusTarget = { index: number; part: 'input' | 'up' | 'down' } | { index: -1; part: 'new' };

interface OrderedListEditorProps {
  /** The list's heading, such as "Rules". */
  label: string;
  /** One item's name in lower case, such as "rule": it names every control ("Move rule 2 up"). */
  itemName: string;
  value: readonly string[];
  onChange: (next: string[]) => void;
  maxItems: number;
  maxLength: number;
  /** The message of each item by index, from the form's validation. */
  itemErrors?: readonly (string | undefined)[];
  /** The message of the whole list (too many items). */
  listError?: string;
  hint?: string;
}

const visuallyHidden = {
  position: 'absolute',
  width: 1,
  height: 1,
  overflow: 'hidden',
  clip: 'rect(0 0 0 0)',
  whiteSpace: 'nowrap',
} as const;

/**
 * JRN-04: an ordered list of short texts (a Setup's rules or confluences). Each item can be edited, removed and moved up
 * or down, with its buttons or with Alt+ArrowUp and Alt+ArrowDown in its text box; a polite live region announces each
 * move, and the focus follows the moved item.
 */
export function OrderedListEditor({
  label,
  itemName,
  value,
  onChange,
  maxItems,
  maxLength,
  itemErrors = [],
  listError,
  hint,
}: OrderedListEditorProps) {
  const id = useId();
  const container = useRef<HTMLDivElement>(null);
  const [draft, setDraft] = useState('');
  const [announcement, setAnnouncement] = useState('');
  const [focus, setFocus] = useState<FocusTarget | null>(null);
  const Item = itemName.charAt(0).toUpperCase() + itemName.slice(1);
  const full = value.length >= maxItems;

  useEffect(() => {
    if (!focus || !container.current) return;
    const find = (part: string, index: number) =>
      container.current?.querySelector<HTMLElement>(`[data-part="${part}"][data-index="${index}"]`);
    const target = find(focus.part, focus.index);
    const usable = target && !(target as HTMLButtonElement).disabled ? target : find('input', focus.index);
    (usable ?? find('new', -1))?.focus();
    setFocus(null);
  }, [focus]);

  function move(from: number, to: number, part: 'input' | 'up' | 'down') {
    if (to < 0 || to >= value.length) return;
    onChange(moveItem(value, from, to));
    setAnnouncement(`${Item} ${from + 1} moved to position ${to + 1} of ${value.length}.`);
    setFocus({ index: to, part });
  }

  function remove(index: number) {
    onChange(value.filter((_, i) => i !== index));
    setAnnouncement(`${Item} ${index + 1} removed.`);
    setFocus(
      value.length > 1 ? { index: Math.min(index, value.length - 2), part: 'input' } : { index: -1, part: 'new' },
    );
  }

  function add() {
    const text = draft.trim();
    if (text === '' || full) return;
    onChange([...value, text]);
    setDraft('');
    setAnnouncement(`${Item} added at position ${value.length + 1}.`);
    setFocus({ index: -1, part: 'new' });
  }

  function onItemKeyDown(event: KeyboardEvent<HTMLInputElement>, index: number) {
    if (!event.altKey) return;
    if (event.key === 'ArrowUp') {
      event.preventDefault();
      move(index, index - 1, 'input');
    } else if (event.key === 'ArrowDown') {
      event.preventDefault();
      move(index, index + 1, 'input');
    }
  }

  return (
    <div ref={container} role="group" aria-labelledby={`${id}-label`} style={{ marginBottom: 24 }}>
      <Typography.Text strong id={`${id}-label`}>
        {label}
      </Typography.Text>
      {hint && (
        <Typography.Paragraph type="secondary" style={{ marginBottom: 8 }}>
          {hint}
        </Typography.Paragraph>
      )}
      <ol aria-label={label} style={{ paddingLeft: 24, margin: '8px 0' }}>
        {value.map((text, index) => {
          const error = itemErrors[index];
          return (
            <li key={index} style={{ marginBottom: 8 }}>
              <Space.Compact style={{ width: '100%' }}>
                <Input
                  data-part="input"
                  data-index={index}
                  aria-label={`${Item} ${index + 1}`}
                  aria-invalid={!!error}
                  aria-describedby={error ? `${id}-error-${index}` : undefined}
                  status={error ? 'error' : undefined}
                  value={text}
                  maxLength={maxLength}
                  onChange={(event) => onChange(value.map((item, i) => (i === index ? event.target.value : item)))}
                  onKeyDown={(event) => onItemKeyDown(event, index)}
                />
                <Button
                  data-part="up"
                  data-index={index}
                  aria-label={`Move ${itemName} ${index + 1} up`}
                  disabled={index === 0}
                  onClick={() => move(index, index - 1, 'up')}
                >
                  Up
                </Button>
                <Button
                  data-part="down"
                  data-index={index}
                  aria-label={`Move ${itemName} ${index + 1} down`}
                  disabled={index === value.length - 1}
                  onClick={() => move(index, index + 1, 'down')}
                >
                  Down
                </Button>
                <Button aria-label={`Remove ${itemName} ${index + 1}`} onClick={() => remove(index)}>
                  Remove
                </Button>
              </Space.Compact>
              {error && (
                <Typography.Text type="danger" id={`${id}-error-${index}`}>
                  {error}
                </Typography.Text>
              )}
            </li>
          );
        })}
      </ol>
      <Space.Compact style={{ width: '100%' }}>
        <Input
          data-part="new"
          data-index={-1}
          aria-label={`New ${itemName}`}
          placeholder={full ? `At most ${maxItems} items` : `Add a ${itemName}`}
          value={draft}
          maxLength={maxLength}
          disabled={full}
          onChange={(event) => setDraft(event.target.value)}
          onKeyDown={(event) => {
            if (event.key === 'Enter') {
              event.preventDefault();
              add();
            }
          }}
        />
        <Button onClick={add} disabled={full || draft.trim() === ''}>
          Add {itemName}
        </Button>
      </Space.Compact>
      <Typography.Text type="secondary" style={{ display: 'block' }}>
        {value.length} of {maxItems}. Move an item with its Up and Down buttons, or with Alt+Arrow keys in its text box.
      </Typography.Text>
      {listError && (
        <Typography.Text type="danger" role="alert">
          {listError}
        </Typography.Text>
      )}
      <div aria-live="polite" style={visuallyHidden}>
        {announcement}
      </div>
    </div>
  );
}
