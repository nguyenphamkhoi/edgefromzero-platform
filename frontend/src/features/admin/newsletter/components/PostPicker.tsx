import { Button, Form, Select, Space } from 'antd';
import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useStaffPosts } from '../../posts/api';
import { useCreateNewsletterIssueFromPost } from '../api';
import { IssueErrorAlert } from './IssueErrorAlert';

const PICKER_SIZE = 20;

/**
 * "Start from a post": a search over published posts; the chosen post becomes a draft with its title as subject and its
 * excerpt plus a link to the post as body (`createNewsletterIssueFromPost`).
 */
export function PostPicker() {
  const navigate = useNavigate();
  const [q, setQ] = useState('');
  const [postId, setPostId] = useState<string | undefined>();
  const posts = useStaffPosts({
    scope: 'all',
    status: 'PUBLISHED',
    q: q.trim() === '' ? undefined : q.trim(),
    page: 0,
    size: PICKER_SIZE,
  });
  const fromPost = useCreateNewsletterIssueFromPost();

  function start() {
    if (!postId) return;
    fromPost.mutate(postId, { onSuccess: (created) => navigate(`/admin/newsletter/${created.id}`) });
  }

  return (
    <Form
      layout="vertical"
      noValidate
      onSubmitCapture={(e) => {
        e.preventDefault();
        start();
      }}
    >
      <IssueErrorAlert error={fromPost.error} />
      <Form.Item label="Start from a post" htmlFor="newsletter-from-post" extra="Published posts only.">
        <Space.Compact style={{ width: '100%', maxWidth: 640 }}>
          <Select
            id="newsletter-from-post"
            showSearch={{ filterOption: false, onSearch: setQ }}
            allowClear
            placeholder="Search published posts"
            value={postId}
            onChange={(value: string | undefined) => setPostId(value)}
            loading={posts.isFetching}
            notFoundContent={posts.isFetching ? 'Loading…' : 'No published post found.'}
            options={(posts.data?.items ?? []).map((post) => ({ value: post.id, label: post.title }))}
            style={{ flex: 1 }}
          />
          <Button htmlType="submit" disabled={!postId} loading={fromPost.isPending}>
            Start from this post
          </Button>
        </Space.Compact>
      </Form.Item>
    </Form>
  );
}
