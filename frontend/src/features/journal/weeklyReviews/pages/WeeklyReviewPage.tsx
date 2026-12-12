import { Alert, Button, Card, Col, Empty, Form, Input, List, Row, Space, Spin, Tag, Typography } from 'antd';
import { useEffect } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { Link, useParams } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { formatInZone } from '../../../../shared/time/zonedTime';
import { KpiTiles } from '../../analytics/components/KpiTiles';
import { rValue } from '../../analytics/format';
import { useTimeZone } from '../../trades/api';
import { SignedValue } from '../../trades/components/SignedValue';
import { DIRECTION_LABELS } from '../../trades/types';
import { useRecomputeWeeklyReview, useUpdateWeeklyReview, useWeeklyReview } from '../api';
import { LIMITS, notesSchema, toNotesFormValues, toUpdateRequest, type NotesFormValues } from '../schemas';
import type { WeeklyReview, WeeklyReviewTrade } from '../types';

function problem(error: unknown): string {
  return error instanceof ApiError ? error.message : errorMessage(undefined);
}

/** The best or worst Trade of the week as a link, or a note once it was deleted. */
function TradeCard({
  title,
  trade,
  currency,
}: {
  title: string;
  trade?: WeeklyReviewTrade | null;
  currency?: string | null;
}) {
  return (
    <Card size="small" title={title}>
      {!trade ? (
        <Typography.Text type="secondary">No closed trade this week.</Typography.Text>
      ) : trade.gone ? (
        <Typography.Text type="secondary">This trade was deleted.</Typography.Text>
      ) : (
        <Space wrap>
          <Link to={`/journal/trades/${trade.tradeId}`}>
            {trade.symbol} {trade.direction ? DIRECTION_LABELS[trade.direction] : ''}
          </Link>
          <SignedValue value={trade.rMultiple} suffix="R" />
          <SignedValue value={trade.netResult} suffix={currency ?? undefined} />
        </Space>
      )}
    </Card>
  );
}

const TEXTS: { name: keyof NotesFormValues; label: string; extra: string }[] = [
  { name: 'notes', label: 'Notes', extra: 'What happened this week, what worked and what did not.' },
  { name: 'focusNextWeek', label: 'Focus for next week', extra: 'The one or two things to work on next week.' },
];

/** The notes, the focus for next week, Save, Complete or Reopen, and Recompute while the review is open. */
function ReviewForm({ review }: { review: WeeklyReview }) {
  const update = useUpdateWeeklyReview();
  const recompute = useRecomputeWeeklyReview();
  const completed = review.completedAt !== null && review.completedAt !== undefined;
  const {
    control,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<NotesFormValues>({ resolver: zodResolver(notesSchema), defaultValues: toNotesFormValues(review) });

  useEffect(() => reset(toNotesFormValues(review)), [review, reset]);

  const save = (complete: boolean) =>
    handleSubmit((values) =>
      update.mutate({ isoWeek: review.isoWeek, request: toUpdateRequest(values, complete, review.version) }),
    );
  const error = update.error ?? recompute.error;

  return (
    <Form layout="vertical" noValidate onSubmitCapture={(e) => void save(completed)(e)} style={{ maxWidth: 720 }}>
      {error !== null && (
        <Alert type="error" role="alert" showIcon title={problem(error)} style={{ marginBottom: 16 }} />
      )}
      {TEXTS.map(({ name, label, extra }) => (
        <Controller
          key={name}
          name={name}
          control={control}
          render={({ field }) => (
            <Form.Item
              label={label}
              htmlFor={`weekly-review-${name}`}
              validateStatus={errors[name] ? 'error' : ''}
              help={errors[name]?.message}
              extra={extra}
            >
              <Input.TextArea
                {...field}
                id={`weekly-review-${name}`}
                rows={5}
                maxLength={LIMITS.textMax}
                showCount
                aria-invalid={!!errors[name]}
              />
            </Form.Item>
          )}
        />
      ))}
      <Space wrap>
        <Button htmlType="submit" loading={update.isPending}>
          Save
        </Button>
        {completed ? (
          <Button onClick={() => void save(false)()} loading={update.isPending}>
            Reopen
          </Button>
        ) : (
          <Button type="primary" onClick={() => void save(true)()} loading={update.isPending}>
            Complete
          </Button>
        )}
        {!completed && (
          <Button
            onClick={() => recompute.mutate({ isoWeek: review.isoWeek, version: review.version })}
            loading={recompute.isPending}
          >
            Recompute
          </Button>
        )}
      </Space>
    </Form>
  );
}

/**
 * JRN-11: `/journal/reviews/:isoWeek`, one Weekly review: the week's figure tiles, top mistakes and best and worst
 * trades (a snapshot; Recompute takes it again while the review is open), the notes and the focus for next week.
 */
export function WeeklyReviewPage() {
  const { isoWeek } = useParams();
  usePageTitle(`Weekly review ${isoWeek ?? ''}`);
  const { timeZone } = useTimeZone();
  const { data: review, isPending, error } = useWeeklyReview(isoWeek);

  return (
    <>
      <Typography.Title level={2}>Weekly review {isoWeek}</Typography.Title>
      <Link to="/journal/reviews">All weekly reviews</Link>
      {error ? (
        <Alert type="error" role="alert" showIcon title={problem(error)} style={{ marginTop: 16 }} />
      ) : isPending || !review ? (
        <Spin />
      ) : (
        <Space direction="vertical" size="large" style={{ width: '100%', marginTop: 16 }}>
          <Space wrap>
            <Typography.Text type="secondary">
              {formatInZone(review.from, timeZone)} to {formatInZone(review.to, timeZone)}
            </Typography.Text>
            {review.completedAt ? <Tag color="green">Completed</Tag> : <Tag color="gold">Open</Tag>}
          </Space>
          <section aria-label="Figures">
            <KpiTiles analytics={review.figures} />
          </section>
          <Row gutter={[16, 16]}>
            <Col xs={24} md={12}>
              <TradeCard title="Best trade" trade={review.bestTrade} currency={review.figures.currency} />
            </Col>
            <Col xs={24} md={12}>
              <TradeCard title="Worst trade" trade={review.worstTrade} currency={review.figures.currency} />
            </Col>
          </Row>
          <List
            header={<Typography.Title level={4}>Top mistakes</Typography.Title>}
            aria-label="Top mistakes"
            dataSource={review.topMistakes}
            locale={{ emptyText: <Empty description="No mistakes recorded this week." /> }}
            renderItem={(mistake) => (
              <List.Item>
                <Space wrap>
                  <Typography.Text strong>{mistake.name}</Typography.Text>
                  <Typography.Text>
                    {mistake.count} trade{mistake.count === 1 ? '' : 's'}
                  </Typography.Text>
                  <Typography.Text type="secondary">Cost {rValue(mistake.totalCostR)}</Typography.Text>
                </Space>
              </List.Item>
            )}
          />
          <ReviewForm review={review} />
        </Space>
      )}
    </>
  );
}
