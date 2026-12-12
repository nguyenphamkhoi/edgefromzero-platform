import { Space, Tag, Typography } from 'antd';
import { Link } from 'react-router-dom';
import { TagChips } from '../../forum/components/TagChips';
import { replies, threadPath } from '../../forum/threadRules';
import type { SearchThreadHit } from '../types';
import { Snippet } from './Snippet';

/**
 * The Forum tab of `/search/` (CMS-09): a plain list, each hit linking to its thread with its Category, replies, solved
 * state, Tags (FRM-02) and highlighted snippet. FRM-11 adds the filters.
 */
export function ThreadHits({ items }: { items: SearchThreadHit[] }) {
  return (
    <ul style={{ listStyle: 'none', margin: 0, padding: 0 }}>
      {items.map((hit) => (
        <li key={hit.number} style={{ margin: '0 0 24px' }}>
          <article>
            <Typography.Title level={3} style={{ marginBottom: 4, fontSize: 18 }}>
              <Link to={threadPath(hit.number, hit.slug)}>{hit.title}</Link>
            </Typography.Title>
            <Space size="small" wrap>
              <Typography.Text type="secondary">{hit.categoryName}</Typography.Text>
              <Typography.Text type="secondary">{replies(hit.replyCount)}</Typography.Text>
              {hit.solved && <Tag color="green">Solved</Tag>}
              <TagChips tags={hit.tags} />
            </Space>
            <Snippet segments={hit.snippet} />
          </article>
        </li>
      ))}
    </ul>
  );
}
