import { Tag } from 'antd';
import { Link } from 'react-router-dom';
import { tagPath } from '../threadRules';
import type { ThreadTag } from '../types';

/** FRM-02: a thread's Tags as chips that open `/forum/tag/<slug>`; the names are plain text. */
export function TagChips({ tags }: { tags: ThreadTag[] }) {
  if (tags.length === 0) return null;
  return (
    <>
      {tags.map((tag) => (
        <Tag key={tag.slug} color="blue">
          <Link to={tagPath(tag.slug)}>{tag.name}</Link>
        </Tag>
      ))}
    </>
  );
}
