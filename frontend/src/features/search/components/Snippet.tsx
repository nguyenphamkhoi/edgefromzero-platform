import { Typography } from 'antd';
import type { SnippetSegment } from '../types';

/**
 * A search snippet built from the server's segments (CMS-09): every segment is rendered as text, a matching one inside
 * `<mark>`, so no markup from the server ever reaches the page.
 */
export function Snippet({ segments }: { segments: SnippetSegment[] }) {
  if (segments.length === 0) return null;
  return (
    <Typography.Paragraph style={{ margin: '8px 0' }}>
      {segments.map((segment, index) =>
        segment.match ? <mark key={index}>{segment.text}</mark> : <span key={index}>{segment.text}</span>,
      )}
    </Typography.Paragraph>
  );
}
