import { Typography } from 'antd';
import type { TocEntry } from '../headings';

/** The Post's `h2` and `h3` as links to their ids (CMS-12); shown only with two entries or more. */
export function TableOfContents({ entries }: { entries: TocEntry[] }) {
  if (entries.length < 2) return null;
  return (
    <nav aria-label="Table of contents" style={{ margin: '16px 0', padding: '12px 16px', background: '#fafafa' }}>
      <Typography.Text strong>On this page</Typography.Text>
      <ul style={{ listStyle: 'none', margin: '8px 0 0', padding: 0 }}>
        {entries.map((entry) => (
          <li key={entry.id} style={{ paddingLeft: entry.level === 3 ? 16 : 0, margin: '4px 0' }}>
            <a href={`#${entry.id}`}>{entry.text}</a>
          </li>
        ))}
      </ul>
    </nav>
  );
}
