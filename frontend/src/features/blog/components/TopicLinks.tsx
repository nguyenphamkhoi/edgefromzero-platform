import { Space, Tag } from 'antd';
import type { CSSProperties } from 'react';
import { Link } from 'react-router-dom';
import { topicPath, type TopicView } from '../types';

interface TopicLinksProps {
  topics: TopicView[];
  style?: CSSProperties;
}

/** A Post's Topics as links to their Topic pages (CMS-05); nothing when the Post has none. */
export function TopicLinks({ topics, style }: TopicLinksProps) {
  if (topics.length === 0) return null;
  return (
    <Space size={[4, 4]} wrap style={style}>
      {topics.map((topic) => (
        <Tag key={topic.slug}>
          <Link to={topicPath(topic.slug)}>{topic.name}</Link>
        </Tag>
      ))}
    </Space>
  );
}
