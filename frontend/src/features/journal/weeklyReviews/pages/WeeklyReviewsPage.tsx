import { Alert, Button, Empty, Form, Input, Pagination, Space, Spin, Table, Tag, Typography } from 'antd';
import { useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { Link, useNavigate } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { formatInZone } from '../../../../shared/time/zonedTime';
import { useTimeZone } from '../../trades/api';
import { SignedValue } from '../../trades/components/SignedValue';
import { useCreateWeeklyReview, useWeeklyReviews } from '../api';
import { pastWeekSchema, type PastWeekFormValues } from '../schemas';
import type { WeeklyReviewSummary } from '../types';

const PAGE_SIZE = 20;

function problem(error: unknown): string {
  return error instanceof ApiError ? error.message : errorMessage(undefined);
}

/** "Review a past week": creates the review of an ended ISO week by hand, then opens it. */
function PastWeekForm() {
  const navigate = useNavigate();
  const create = useCreateWeeklyReview();
  const {
    control,
    handleSubmit,
    formState: { errors },
  } = useForm<PastWeekFormValues>({ resolver: zodResolver(pastWeekSchema), defaultValues: { isoWeek: '' } });

  return (
    <Form
      layout="inline"
      noValidate
      aria-label="Review a past week"
      onSubmitCapture={(e) =>
        void handleSubmit((values) =>
          create.mutate(values.isoWeek, {
            onSuccess: (review) => void navigate(`/journal/reviews/${review.isoWeek}`),
          }),
        )(e)
      }
      style={{ marginBottom: 16, rowGap: 8 }}
    >
      <Controller
        name="isoWeek"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Review a past week"
            htmlFor="weekly-review-week"
            validateStatus={errors.isoWeek ? 'error' : ''}
            help={errors.isoWeek?.message}
          >
            <Input
              {...field}
              id="weekly-review-week"
              type="week"
              placeholder="2026-W50"
              aria-invalid={!!errors.isoWeek}
              style={{ width: 180 }}
            />
          </Form.Item>
        )}
      />
      <Button type="primary" htmlType="submit" loading={create.isPending}>
        Create review
      </Button>
      {create.error !== null && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={problem(create.error)}
          style={{ marginTop: 8, width: '100%' }}
        />
      )}
    </Form>
  );
}

/**
 * JRN-11: `/journal/reviews`, the member's Weekly reviews, newest week first (week, trades, total R, completed). A
 * review is created each Monday for the week just ended; an earlier week can be reviewed by hand.
 */
export function WeeklyReviewsPage() {
  usePageTitle('Weekly reviews');
  const { timeZone } = useTimeZone();
  const [page, setPage] = useState(0);
  const { data, isPending, isFetching, isError, error } = useWeeklyReviews(page, PAGE_SIZE);
  const items = data?.items ?? [];

  return (
    <>
      <Typography.Title level={2}>Weekly reviews</Typography.Title>
      <Typography.Paragraph type="secondary">
        Each Monday morning a review of the week just ended is ready, with its figures, top mistakes and best and worst
        trades. Write your notes and the focus for next week, then complete it.
      </Typography.Paragraph>
      <PastWeekForm />
      {isError && <Alert type="error" role="alert" showIcon title={problem(error)} style={{ marginBottom: 16 }} />}
      <Spin spinning={isFetching}>
        {!isPending && items.length === 0 ? (
          <Empty description="No weekly reviews yet. The first one comes the Monday after a week with a closed trade." />
        ) : (
          <Table<WeeklyReviewSummary>
            rowKey="isoWeek"
            dataSource={items}
            pagination={false}
            aria-label="Weekly reviews"
            columns={[
              {
                title: 'Week',
                key: 'isoWeek',
                render: (_, review) => <Link to={`/journal/reviews/${review.isoWeek}`}>{review.isoWeek}</Link>,
              },
              { title: 'Trades', dataIndex: 'tradeCount', key: 'tradeCount' },
              {
                title: 'Total R',
                key: 'totalR',
                render: (_, review) => <SignedValue value={review.totalR} suffix="R" />,
              },
              {
                title: 'Status',
                key: 'completed',
                render: (_, review) =>
                  review.completed ? <Tag color="green">Completed</Tag> : <Tag color="gold">Open</Tag>,
              },
              {
                title: 'Created',
                key: 'createdAt',
                render: (_, review) => (
                  <Typography.Text type="secondary">{formatInZone(review.createdAt, timeZone)}</Typography.Text>
                ),
              },
            ]}
          />
        )}
      </Spin>
      {(data?.total ?? 0) > PAGE_SIZE && (
        <Space style={{ marginTop: 16 }}>
          <Pagination
            current={page + 1}
            pageSize={PAGE_SIZE}
            total={data?.total ?? 0}
            showSizeChanger={false}
            onChange={(next) => setPage(next - 1)}
          />
        </Space>
      )}
    </>
  );
}
