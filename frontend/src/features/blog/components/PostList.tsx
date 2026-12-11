import { Space, Tag, Typography } from 'antd';
import { Link } from 'react-router-dom';
import { postPath, type PostSummary } from '../types';
import { ReadingMeta } from './ReadingMeta';

/** Published Posts as a list (CMS-12): the display title as the link, the date, the Reading time, Excerpt and Topics. */
export function PostList({ posts }: { posts: PostSummary[] }) {
  return (
    <ul style={{ listStyle: 'none', margin: 0, padding: 0 }}>
      {posts.map((post) => (
        <li key={post.slug} style={{ margin: '0 0 24px' }}>
          <article>
            <Typography.Title level={3} style={{ marginBottom: 4 }}>
              <Link to={postPath(post.slug)}>{post.displayTitle}</Link>
            </Typography.Title>
            <ReadingMeta publishedAt={post.publishedAt} readingMinutes={post.readingMinutes} />
            <Typography.Paragraph style={{ margin: '8px 0' }}>{post.excerpt}</Typography.Paragraph>
            {post.topics.length > 0 && (
              <Space size={[4, 4]} wrap>
                {post.topics.map((topic) => (
                  <Tag key={topic.slug}>{topic.name}</Tag>
                ))}
              </Space>
            )}
          </article>
        </li>
      ))}
    </ul>
  );
}
