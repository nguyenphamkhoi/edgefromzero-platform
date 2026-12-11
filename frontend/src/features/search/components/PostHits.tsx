import { Typography } from 'antd';
import { Link } from 'react-router-dom';
import { postPath } from '../../blog/types';
import type { SearchPostHit } from '../types';
import { Snippet } from './Snippet';

function day(iso: string): string {
  return new Date(iso).toLocaleDateString('en-GB', { dateStyle: 'long' });
}

/** The Posts tab of `/search/`: each hit links to its Post, with its date, excerpt and highlighted snippet. */
export function PostHits({ items }: { items: SearchPostHit[] }) {
  return (
    <ul style={{ listStyle: 'none', margin: 0, padding: 0 }}>
      {items.map((hit) => (
        <li key={hit.slug} style={{ margin: '0 0 24px' }}>
          <article>
            <Typography.Title level={3} style={{ marginBottom: 4, fontSize: 18 }}>
              <Link to={postPath(hit.slug)}>
                {hit.kind === 'gotcha' ? (
                  <code style={{ whiteSpace: 'pre-wrap', wordBreak: 'break-word' }}>{hit.displayTitle}</code>
                ) : (
                  hit.displayTitle
                )}
              </Link>
            </Typography.Title>
            <Typography.Text type="secondary">
              <time dateTime={hit.publishedAt}>{day(hit.publishedAt)}</time>
            </Typography.Text>
            <Typography.Paragraph style={{ margin: '8px 0 0' }}>{hit.excerpt}</Typography.Paragraph>
            <Snippet segments={hit.snippet} />
          </article>
        </li>
      ))}
    </ul>
  );
}
