import { Alert, Button, Form, Input, Radio, Select, Space, Table, Tag, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { useStaffPosts } from '../api';
import {
  KIND_LABELS,
  POST_STATUSES,
  SITE_AUTHOR,
  STATUS_LABELS,
  type PostKind,
  type PostListItem,
  type PostQuery,
  type PostScope,
  type PostStatus,
} from '../types';

interface FilterValues {
  q?: string;
  status?: PostStatus;
}

const PAGE_SIZE = 25;

const columns: ColumnsType<PostListItem> = [
  {
    title: 'Title',
    dataIndex: 'title',
    render: (title: string, row) => <Link to={`/admin/posts/${row.id}`}>{title}</Link>,
  },
  { title: 'Status', dataIndex: 'status', render: (status: PostStatus) => <Tag>{STATUS_LABELS[status]}</Tag> },
  { title: 'Kind', dataIndex: 'kind', render: (kind: PostKind) => KIND_LABELS[kind] },
  {
    title: 'Topics',
    dataIndex: 'topics',
    render: (topics: PostListItem['topics']) => topics.map((topic) => <Tag key={topic.slug}>{topic.name}</Tag>),
  },
  {
    title: 'Author',
    dataIndex: 'author',
    render: (author: PostListItem['author']) => author?.displayName ?? SITE_AUTHOR,
  },
  { title: 'Updated', dataIndex: 'updatedAt', render: (value: string) => new Date(value).toLocaleString() },
  { title: 'Views', dataIndex: 'views', align: 'right', render: (views: number) => views.toLocaleString() },
];

function PostsContent() {
  const navigate = useNavigate();
  const [scope, setScope] = useState<PostScope>('mine');
  const [filters, setFilters] = useState<FilterValues>({});
  const [page, setPage] = useState(0);
  const query: PostQuery = { scope, ...filters, page, size: PAGE_SIZE };
  const { data, isFetching, isError, error } = useStaffPosts(query);

  return (
    <>
      <Space wrap style={{ marginBottom: 16 }}>
        <Can perm="POST_PUBLISH">
          <Radio.Group
            aria-label="Whose posts"
            optionType="button"
            value={scope}
            onChange={(e) => {
              setScope(e.target.value as PostScope);
              setPage(0);
            }}
            options={[
              { value: 'mine', label: 'My posts' },
              { value: 'all', label: 'All posts' },
            ]}
          />
        </Can>
        <Button type="primary" onClick={() => navigate('/admin/posts/new')}>
          New post
        </Button>
      </Space>
      <Form<FilterValues>
        layout="inline"
        noValidate
        style={{ marginBottom: 16, rowGap: 8 }}
        onFinish={(values) => {
          const q = values.q?.trim();
          setFilters({ q: q ? q : undefined, status: values.status });
          setPage(0);
        }}
      >
        <Form.Item name="q" label="Search" extra="Words in the title">
          <Input allowClear />
        </Form.Item>
        <Form.Item name="status" label="Status">
          <Select
            allowClear
            style={{ width: 160 }}
            options={POST_STATUSES.map((s) => ({ value: s, label: STATUS_LABELS[s] }))}
          />
        </Form.Item>
        <Form.Item>
          <Button htmlType="submit">Filter</Button>
        </Form.Item>
      </Form>
      {isError && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={error instanceof ApiError ? error.message : errorMessage(undefined)}
          style={{ marginBottom: 16 }}
        />
      )}
      <Table<PostListItem>
        rowKey="id"
        columns={columns}
        dataSource={data?.items ?? []}
        loading={isFetching}
        locale={{ emptyText: 'No posts yet.' }}
        pagination={{
          current: page + 1,
          pageSize: PAGE_SIZE,
          total: data?.total ?? 0,
          showSizeChanger: false,
          onChange: (next) => setPage(next - 1),
        }}
      />
    </>
  );
}

export function PostsPage() {
  usePageTitle('Posts');
  return (
    <>
      <Typography.Title level={2}>Posts</Typography.Title>
      <Can perm="POST_WRITE" fallback={<Alert type="warning" showIcon title="You may not write posts." />}>
        <PostsContent />
      </Can>
    </>
  );
}
