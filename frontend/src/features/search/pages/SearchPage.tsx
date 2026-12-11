import { Alert, Button, Empty, Form, Input, Space, Tabs, Typography } from 'antd';
import { useEffect, useId } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { useSearchParams } from 'react-router-dom';
import { ApiError } from '../../../shared/api/ApiError';
import { errorMessage } from '../../../shared/api/errorMessages';
import { PageSpinner } from '../../../shared/components/PageSpinner';
import { zodResolver } from '../../../shared/forms/zodResolver';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { Pager } from '../../blog/components/Pager';
import { useSiteSearch } from '../api';
import { PostHits } from '../components/PostHits';
import { ThreadHits } from '../components/ThreadHits';
import { searchSchema, type SearchFormData, type SearchFormValues } from '../schemas';
import { MAX_QUERY, MIN_QUERY, SEARCH_PAGE_SIZE, type SearchTab, type SiteSearchResult } from '../types';

/** The address of `/search/` for a query, a tab and a page (from 1); the defaults are left out. */
function searchParams(q: string, tab: SearchTab, page: number): Record<string, string> {
  return {
    q,
    ...(tab === 'forum' ? { tab } : {}),
    ...(page > 1 ? { page: String(page) } : {}),
  };
}

function section(data: SiteSearchResult | undefined, tab: SearchTab) {
  return tab === 'posts' ? data?.posts : data?.threads;
}

/**
 * `/search/` (CMS-09, ADR 0015): the query, tab and page live in the address (`?q=&tab=posts|forum&page=`). The first
 * page of each tab and both counts come from one `scope=all` request; a later page of a tab asks that tab's scope
 * alone. A query shorter than 2 characters sends no request.
 */
export function SearchPage() {
  usePageTitle('Search');
  const id = useId();
  const [params, setParams] = useSearchParams();
  const q = (params.get('q') ?? '').trim();
  const tab: SearchTab = params.get('tab') === 'forum' ? 'forum' : 'posts';
  const page = Math.max(1, Number.parseInt(params.get('page') ?? '1', 10) || 1);
  const valid = q.length >= MIN_QUERY && q.length <= MAX_QUERY;

  const overview = useSiteSearch(q, 'all', 0, SEARCH_PAGE_SIZE, valid);
  const paged = useSiteSearch(q, tab, page - 1, SEARCH_PAGE_SIZE, valid && page > 1);
  const current = page > 1 ? paged : overview;

  const {
    control,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<SearchFormValues, unknown, SearchFormData>({
    resolver: zodResolver(searchSchema),
    defaultValues: { q },
  });

  // Back and forward change the address: the field follows it.
  useEffect(() => {
    reset({ q });
  }, [q, reset]);

  function onSubmit(values: SearchFormData) {
    setParams(searchParams(values.q, tab, 1));
  }

  function showTab(next: string) {
    setParams(searchParams(q, next === 'forum' ? 'forum' : 'posts', 1));
  }

  function showPage(next: number) {
    setParams(searchParams(q, tab, next));
    window.scrollTo?.(0, 0);
  }

  const inputId = `${id}-q`;
  const fieldError = errors.q?.message;
  const error = current.error instanceof ApiError ? current.error : undefined;
  const results = section(current.data, tab);

  function tabContent(which: SearchTab) {
    if (which !== tab) return null;
    if (current.isPending) return <PageSpinner />;
    if (current.isError) {
      return (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={error ? errorMessage(error.code, error.retryAfter) : errorMessage(undefined)}
        />
      );
    }
    if (!results || results.items.length === 0) return <Empty description="No results" />;
    return (
      <>
        {which === 'posts' && current.data?.posts && <PostHits items={current.data.posts.items} />}
        {which === 'forum' && current.data?.threads && <ThreadHits items={current.data.threads.items} />}
        <Pager page={page} pageSize={SEARCH_PAGE_SIZE} total={results.total} onChange={showPage} />
      </>
    );
  }

  const postCount = overview.data?.posts?.total;
  const forumCount = overview.data?.threads?.total;

  return (
    <section style={{ maxWidth: 760, margin: '0 auto' }}>
      <Typography.Title level={1}>Search</Typography.Title>
      <Form layout="vertical" noValidate role="search" onSubmitCapture={(e) => void handleSubmit(onSubmit)(e)}>
        <Controller
          name="q"
          control={control}
          render={({ field }) => (
            <Form.Item
              label="Search posts and the forum"
              htmlFor={inputId}
              validateStatus={fieldError ? 'error' : ''}
              help={fieldError}
            >
              <Space.Compact style={{ width: '100%' }}>
                <Input {...field} id={inputId} type="search" aria-invalid={!!fieldError} />
                <Button type="primary" htmlType="submit">
                  Search
                </Button>
              </Space.Compact>
            </Form.Item>
          )}
        />
      </Form>
      {!valid && (
        <Typography.Paragraph type="secondary" role="status">
          {q.length > MAX_QUERY
            ? `Use at most ${MAX_QUERY} characters.`
            : `Type at least ${MIN_QUERY} characters to search.`}
        </Typography.Paragraph>
      )}
      {valid && (
        <Tabs
          activeKey={tab}
          onChange={showTab}
          items={[
            {
              key: 'posts',
              label: postCount === undefined ? 'Posts' : `Posts (${postCount})`,
              children: tabContent('posts'),
            },
            {
              key: 'forum',
              label: forumCount === undefined ? 'Forum' : `Forum (${forumCount})`,
              children: tabContent('forum'),
            },
          ]}
        />
      )}
    </section>
  );
}
