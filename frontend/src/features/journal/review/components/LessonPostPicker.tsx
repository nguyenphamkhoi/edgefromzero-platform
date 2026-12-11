import { Alert, Button, Input, List, Space, Typography } from 'antd';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useFindLessonPost, useLessonPostSearch } from '../api';
import type { LessonPostChoice, PostHit } from '../types';

interface LessonPostPickerProps {
  value: LessonPostChoice | null;
  onChange: (next: LessonPostChoice | null) => void;
  disabled?: boolean;
}

function problem(error: unknown): string {
  return error instanceof ApiError ? error.message : errorMessage(undefined);
}

/**
 * JRN-08: links a blog lesson to the Review. Searches the published posts (the public search, posts only); the chosen
 * post's id is stored. A linked post that is no longer published shows a note and stays until it is removed.
 */
export function LessonPostPicker({ value, onChange, disabled }: LessonPostPickerProps) {
  const [typed, setTyped] = useState('');
  const [q, setQ] = useState('');
  const search = useLessonPostSearch(q);
  const find = useFindLessonPost();
  const [choosing, setChoosing] = useState<string | null>(null);
  const [chooseError, setChooseError] = useState<unknown>(null);

  function runSearch() {
    setChooseError(null);
    setQ(typed.trim());
  }

  function choose(hit: PostHit) {
    setChoosing(hit.slug);
    setChooseError(null);
    find(hit.slug)
      .then((post) => {
        onChange({ id: post.id, slug: post.slug, title: post.title });
        setTyped('');
        setQ('');
      })
      .catch((error: unknown) => setChooseError(error))
      .finally(() => setChoosing(null));
  }

  const hits = search.data?.posts?.items ?? [];
  const failure: unknown = search.error ?? chooseError;
  const tooShort = q.length > 0 && q.length < 2;

  return (
    <Space direction="vertical" style={{ width: '100%' }}>
      {value && value.title && value.slug && (
        <Space wrap>
          <Typography.Text>Linked lesson:</Typography.Text>
          <Link to={`/posts/${value.slug}/`} target="_blank" rel="noopener noreferrer">
            {value.title}
          </Link>
          <Button size="small" disabled={disabled} onClick={() => onChange(null)}>
            Remove link
          </Button>
        </Space>
      )}
      {value && !value.title && (
        <Space wrap>
          <Typography.Text type="warning">The linked lesson post is no longer published.</Typography.Text>
          <Button size="small" disabled={disabled} onClick={() => onChange(null)}>
            Remove link
          </Button>
        </Space>
      )}
      <Space.Compact style={{ width: '100%', maxWidth: 480 }}>
        <Input
          aria-label="Search published posts"
          placeholder="Search the blog for a lesson"
          value={typed}
          disabled={disabled}
          onChange={(event) => setTyped(event.target.value)}
          onKeyDown={(event) => {
            if (event.key === 'Enter') {
              event.preventDefault();
              runSearch();
            }
          }}
        />
        <Button htmlType="button" disabled={disabled} onClick={runSearch}>
          Search
        </Button>
      </Space.Compact>
      {tooShort && <Typography.Text type="secondary">Type at least 2 characters.</Typography.Text>}
      {failure !== null && failure !== undefined && (
        <Alert type="error" role="alert" showIcon title={problem(failure)} />
      )}
      {q.length >= 2 && search.data && (
        <List<PostHit>
          size="small"
          bordered
          aria-label="Published posts"
          loading={search.isFetching}
          dataSource={hits}
          locale={{ emptyText: 'No published post matches.' }}
          renderItem={(hit) => (
            <List.Item
              key={hit.slug}
              actions={[
                <Button
                  key="use"
                  size="small"
                  aria-label={`Use “${hit.displayTitle}” as the lesson`}
                  loading={choosing === hit.slug}
                  disabled={disabled || (choosing !== null && choosing !== hit.slug)}
                  onClick={() => choose(hit)}
                >
                  Use
                </Button>,
              ]}
            >
              {hit.displayTitle}
            </List.Item>
          )}
        />
      )}
    </Space>
  );
}
