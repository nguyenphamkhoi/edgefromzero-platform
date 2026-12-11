import { createElement, useCallback, type ReactNode } from 'react';
import { RichTextView, type HeadingSlot } from '../../../shared/richtext/RichTextView';
import { stripMarker, timestampUrl, type TocEntry } from '../headings';

interface PostBodyProps {
  html: string;
  /** The body's table of contents (`buildToc` of the same HTML): the ids its headings carry. */
  toc: TocEntry[];
  youtubeId?: string | null;
}

/** Drops the trailing `[t=m:ss]` marker from the last text of a heading's rendered children. */
function withoutMarker(nodes: ReactNode[]): ReactNode[] {
  const last = nodes.at(-1);
  if (typeof last !== 'string') return nodes;
  return [...nodes.slice(0, -1), stripMarker(last)];
}

/**
 * A Post's body (CMS-12), only through `RichTextView`: YouTube placeholders, code blocks with the copy button and
 * callouts come from it. Each `h2` and `h3` gets its table-of-contents id; a heading's `[t=m:ss]` marker becomes a
 * "▶ m:ss" link to the Post's video at that second, or is dropped when the Post has no video.
 */
export function PostBody({ html, toc, youtubeId }: PostBodyProps) {
  const renderHeading = useCallback(
    ({ tag, index, key, children }: HeadingSlot) => {
      const entry = toc[index];
      const link =
        entry?.seconds != null && youtubeId ? (
          <a
            key="t"
            href={timestampUrl(youtubeId, entry.seconds)}
            target="_blank"
            rel="noopener noreferrer"
            style={{ marginLeft: 8, fontSize: '0.75em', fontWeight: 'normal' }}
          >
            ▶ {entry.label}
          </a>
        ) : null;
      return createElement(tag, { key, id: entry?.id }, ...withoutMarker(children), link);
    },
    [toc, youtubeId],
  );
  return <RichTextView html={html} renderHeading={renderHeading} />;
}
