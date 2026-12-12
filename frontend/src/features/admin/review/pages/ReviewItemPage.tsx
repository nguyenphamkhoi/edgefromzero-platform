import { useQueryClient } from '@tanstack/react-query';
import { Alert, Col, Descriptions, Row, Space, Tag, Typography } from 'antd';
import { useMemo, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { PageSpinner } from '../../../../shared/components/PageSpinner';
import { htmlToText } from '../../../../shared/diff/wordDiff';
import { WordDiffView } from '../../../../shared/diff/WordDiffView';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { RichTextView } from '../../../../shared/richtext/RichTextView';
import { formatInZone } from '../../../../shared/time/zonedTime';
import { useMyProfile } from '../../../profile/api';
import { PostWorkflowActions } from '../../posts/components/PostWorkflowActions';
import { KIND_LABELS, SITE_AUTHOR } from '../../posts/types';
import { reviewKeys, useReviewItem } from '../api';
import type { ReviewItemView } from '../types';

const BACK = '/admin/review';

function BackLink() {
  return <Link to={BACK}>Back to the review queue</Link>;
}

function Changes({ item }: { item: ReviewItemView }) {
  const { post, base } = item;
  const bodies = useMemo(
    () => ({ old: base ? htmlToText(base.bodyHtml) : '', new: htmlToText(post.bodyHtml) }),
    [base, post.bodyHtml],
  );
  return (
    <>
      <Typography.Title level={4}>Title</Typography.Title>
      <WordDiffView oldText={base?.title ?? ''} newText={post.title} />
      <Typography.Title level={4}>Excerpt</Typography.Title>
      <WordDiffView oldText={base?.excerpt ?? ''} newText={post.excerpt} />
      <Typography.Title level={4}>Body</Typography.Title>
      <WordDiffView oldText={bodies.old} newText={bodies.new} />
    </>
  );
}

function ReviewItemContent({ postId }: { postId: string }) {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { data: item, isPending, error } = useReviewItem(postId);
  const timeZone = useMyProfile().data?.timeZone;
  const [stale, setStale] = useState(false);

  if (isPending) return <PageSpinner />;
  if (error instanceof ApiError && error.status === 404) {
    return <Alert type="info" showIcon title="This post is no longer in review." description={<BackLink />} />;
  }
  if (!item) {
    return <Alert type="error" role="alert" showIcon title={errorMessage(undefined)} />;
  }

  const { post, base } = item;

  function done() {
    void queryClient.invalidateQueries({ queryKey: reviewKeys.all });
    navigate(BACK);
  }

  function failed(cause: unknown) {
    if (cause instanceof ApiError && cause.code === 'POST_TRANSITION_INVALID') {
      // Another Administrator acted first: the post has left the queue, so the queue is read again.
      setStale(true);
      void queryClient.invalidateQueries({ queryKey: reviewKeys.lists() });
    }
  }

  return (
    <>
      <Typography.Title level={3}>{post.title}</Typography.Title>
      <Space orientation="vertical" style={{ width: '100%' }}>
        <BackLink />
        <Descriptions size="small" column={{ xs: 1, md: 2 }}>
          <Descriptions.Item label="Author">{post.author?.displayName ?? SITE_AUTHOR}</Descriptions.Item>
          <Descriptions.Item label="Kind">{KIND_LABELS[post.kind]}</Descriptions.Item>
          <Descriptions.Item label="Submitted">
            {formatInZone(post.submittedAt, timeZone)}
            {post.revisionNumber != null && ` (revision ${post.revisionNumber})`}
          </Descriptions.Item>
          <Descriptions.Item label="Compared with">
            {base ? (
              <>
                <Tag color="blue">Republication</Tag>
                Revision {base.revisionNumber}, last published
              </>
            ) : (
              'Never published: the whole post is new'
            )}
          </Descriptions.Item>
        </Descriptions>
        {stale ? (
          <Alert
            type="warning"
            role="alert"
            showIcon
            title="Another administrator acted on this post first, so it has left the review queue."
            description={<BackLink />}
          />
        ) : (
          <PostWorkflowActions
            post={{ id: post.id, status: 'IN_REVIEW', scheduledAt: null, bodyHtml: post.bodyHtml }}
            timeZone={timeZone}
            onDone={done}
            onError={failed}
          />
        )}
      </Space>
      <Row gutter={24}>
        <Col xs={24} lg={12}>
          <Typography.Title level={4} style={{ marginTop: 0 }}>
            Changes
          </Typography.Title>
          <Changes item={item} />
        </Col>
        <Col xs={24} lg={12}>
          <Typography.Title level={4} style={{ marginTop: 0 }}>
            Post
          </Typography.Title>
          <Typography.Paragraph type="secondary">{post.excerpt}</Typography.Paragraph>
          <RichTextView html={post.bodyHtml} />
        </Col>
      </Row>
    </>
  );
}

/** ADM-07: `/admin/review/:postId`, the word diff to the last published Revision and CMS-02's review actions. */
export function ReviewItemPage() {
  usePageTitle('Review');
  const { postId = '' } = useParams<{ postId: string }>();
  return (
    <Can perm="POST_PUBLISH" fallback={<Alert type="warning" showIcon title="You may not review posts." />}>
      <ReviewItemContent postId={postId} />
    </Can>
  );
}
