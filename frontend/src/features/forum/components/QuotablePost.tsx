import { Button, Space } from 'antd';
import { useRef, useState, type ReactNode } from 'react';
import type { QuoteSource } from '../../../shared/richtext/quote';

interface QuotablePostProps {
  /** The quoted author and link; null when the post cannot be quoted (no Handle: the site or a deleted account). */
  source: QuoteSource | null;
  /** Called with the selected text when Quote is pressed; without it no Quote button shows. */
  onQuote?: (source: QuoteSource, text: string) => void;
  /** The post's other actions, shown before Quote. */
  actions?: ReactNode;
  children: ReactNode;
}

/** The text selected inside `container`, or '' when the selection is empty or reaches outside it. */
function selectedText(container: HTMLElement | null): string {
  const selection = window.getSelection();
  if (!container || !selection || selection.isCollapsed || selection.rangeCount === 0) return '';
  if (!container.contains(selection.getRangeAt(0).commonAncestorContainer)) return '';
  return selection.toString().trim();
}

/**
 * A forum post (the first post or a reply) with its action row. Selecting text inside the post shows a "Quote" button
 * (FRM-04 §6) that hands the selection to the composer.
 */
export function QuotablePost({ source, onQuote, actions, children }: QuotablePostProps) {
  const body = useRef<HTMLDivElement>(null);
  const [selection, setSelection] = useState('');
  const check = () => setSelection(selectedText(body.current));
  const quotable = source !== null && onQuote !== undefined && selection !== '';

  return (
    <>
      <div ref={body} onMouseUp={check} onKeyUp={check}>
        {children}
      </div>
      {(actions || quotable) && (
        <Space size="small" wrap style={{ marginTop: 8 }}>
          {actions}
          {quotable && (
            <Button
              size="small"
              onMouseDown={(e) => e.preventDefault()}
              onClick={() => {
                onQuote(source, selection);
                setSelection('');
              }}
            >
              Quote
            </Button>
          )}
        </Space>
      )}
    </>
  );
}
