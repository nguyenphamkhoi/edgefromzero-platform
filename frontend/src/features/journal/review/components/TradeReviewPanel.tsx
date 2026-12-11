import { Alert, Button, Form, Input, Radio, Space, Spin, Typography } from 'antd';
import { Controller, useForm, useWatch } from 'react-hook-form';
import { Link } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { formatInZone } from '../../../../shared/time/zonedTime';
import { useMistakes } from '../../mistakes/api';
import { TradeMistakesField } from '../../mistakes/components/TradeMistakesField';
import { pickerMistakes, type PickerMistake } from '../../mistakes/schemas';
import { EMOTION_LABELS, EMOTIONS, type Emotion } from '../../plan/types';
import { useTimeZone } from '../../trades/api';
import { useSaveTradeReview, useTradeReview } from '../api';
import {
  REVIEW_LIMITS,
  reviewSchema,
  toReviewFormValues,
  toSaveRequest,
  type ReviewFormData,
  type ReviewFormValues,
} from '../schemas';
import { PLAN_FOLLOWED, type TradeReview } from '../types';
import { LessonPostPicker } from './LessonPostPicker';
import { ReviewImages } from './ReviewImages';

const SCALE = [1, 2, 3, 4, 5].map((value) => ({ value, label: String(value) }));

function problem(error: unknown): string {
  return error instanceof ApiError ? error.message : errorMessage(undefined);
}

function ReviewForm({
  tradeId,
  review,
  mistakes,
}: {
  tradeId: string;
  review: TradeReview;
  mistakes: PickerMistake[];
}) {
  const save = useSaveTradeReview(tradeId);
  const { timeZone } = useTimeZone();
  const {
    control,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<ReviewFormValues, unknown, ReviewFormData>({
    resolver: zodResolver(reviewSchema),
    defaultValues: toReviewFormValues(review),
  });

  function submit(values: ReviewFormData) {
    save.mutate(toSaveRequest(values), { onSuccess: (saved) => reset(toReviewFormValues(saved)) });
  }

  const emotions = useWatch({ control, name: 'emotionsAfter' });
  const status = (name: keyof ReviewFormValues) => (errors[name] ? 'error' : '');
  const reviewedAt = save.data?.reviewedAt ?? review.reviewedAt;

  return (
    <Form
      layout="vertical"
      noValidate
      aria-label="Review of the trade"
      onSubmitCapture={(event) => void handleSubmit(submit)(event)}
      style={{ maxWidth: 960 }}
    >
      <Typography.Paragraph type="secondary">
        {reviewedAt
          ? `Reviewed on ${formatInZone(reviewedAt, timeZone)}.`
          : 'Not reviewed yet: this trade is on your "to review" list.'}
      </Typography.Paragraph>
      {save.error !== null && (
        <Alert type="error" role="alert" showIcon title={problem(save.error)} style={{ marginBottom: 16 }} />
      )}
      {save.isSuccess && (
        <Alert type="success" role="status" showIcon title="Review saved." style={{ marginBottom: 16 }} />
      )}
      <Controller
        name="planFollowed"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Did you follow the plan?"
            required
            validateStatus={status('planFollowed')}
            help={errors.planFollowed?.message}
          >
            <Radio.Group
              aria-label="Did you follow the plan?"
              name="planFollowed"
              optionType="button"
              options={PLAN_FOLLOWED.map((option) => ({ value: option.value, label: option.label }))}
              value={field.value}
              onChange={(event) => field.onChange(event.target.value)}
            />
          </Form.Item>
        )}
      />
      <Form.Item
        label="Mistakes"
        validateStatus={status('mistakes')}
        help={errors.mistakes?.message}
        extra={
          <>
            Mark what went wrong and, if you can, what it cost in R. Edit the list itself on the{' '}
            <Link to="/journal/mistakes">Mistakes</Link> page.
          </>
        }
      >
        <Controller
          name="mistakes"
          control={control}
          render={({ field }) => {
            const costErrors: Record<string, string | undefined> = {};
            field.value.forEach((choice, index) => {
              costErrors[choice.mistakeId] = errors.mistakes?.[index]?.costR?.message;
            });
            return (
              <TradeMistakesField
                value={field.value}
                onChange={field.onChange}
                mistakes={mistakes}
                costErrors={costErrors}
                disabled={save.isPending}
              />
            );
          }}
        />
      </Form.Item>
      <Controller
        name="emotionsAfter"
        control={control}
        render={({ field }) => (
          <Form.Item label="Emotions after the trade">
            <Space wrap role="group" aria-label="Emotions after the trade">
              {EMOTIONS.map((emotion: Emotion) => {
                const selected = field.value.includes(emotion);
                return (
                  <Button
                    key={emotion}
                    size="small"
                    shape="round"
                    type={selected ? 'primary' : 'default'}
                    aria-pressed={selected}
                    onClick={() =>
                      field.onChange(
                        selected ? field.value.filter((item) => item !== emotion) : [...field.value, emotion],
                      )
                    }
                  >
                    {EMOTION_LABELS[emotion]}
                  </Button>
                );
              })}
            </Space>
          </Form.Item>
        )}
      />
      <Controller
        name="emotionAfterIntensity"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Intensity"
            validateStatus={status('emotionAfterIntensity')}
            help={errors.emotionAfterIntensity?.message}
            extra={emotions.length === 0 ? 'Choose an emotion first.' : '1 is faint, 5 is overwhelming.'}
          >
            <Radio.Group
              aria-label="Intensity"
              name="emotionAfterIntensity"
              optionType="button"
              options={SCALE}
              disabled={emotions.length === 0}
              value={field.value}
              onChange={(event) => field.onChange(event.target.value as number)}
            />
          </Form.Item>
        )}
      />
      <Controller
        name="wentWell"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="What went well"
            htmlFor="review-went-well"
            validateStatus={status('wentWell')}
            help={errors.wentWell?.message}
          >
            <Input.TextArea
              id="review-went-well"
              value={field.value}
              onChange={field.onChange}
              onBlur={field.onBlur}
              autoSize={{ minRows: 2, maxRows: 8 }}
              maxLength={REVIEW_LIMITS.textMax}
              aria-invalid={!!errors.wentWell}
            />
          </Form.Item>
        )}
      />
      <Controller
        name="lesson"
        control={control}
        render={({ field }) => (
          <Form.Item
            label="Lesson"
            htmlFor="review-lesson"
            validateStatus={status('lesson')}
            help={errors.lesson?.message}
            extra="What you take into the next trade."
          >
            <Input.TextArea
              id="review-lesson"
              value={field.value}
              onChange={field.onChange}
              onBlur={field.onBlur}
              autoSize={{ minRows: 2, maxRows: 8 }}
              maxLength={REVIEW_LIMITS.textMax}
              aria-invalid={!!errors.lesson}
            />
          </Form.Item>
        )}
      />
      <Controller
        name="lessonPost"
        control={control}
        render={({ field }) => (
          <Form.Item label="Lesson post" extra="Link a blog post that teaches this lesson.">
            <LessonPostPicker value={field.value} onChange={field.onChange} disabled={save.isPending} />
          </Form.Item>
        )}
      />
      <Button type="primary" htmlType="submit" loading={save.isPending}>
        Save review
      </Button>
    </Form>
  );
}

/**
 * JRN-08: the Review tab of a closed Trade. The entry and exit screenshots side by side, then the Review: plan
 * followed, the Mistakes with their cost (JRN-09's `TradeMistakesField`), emotions after, what went well, the lesson
 * and a lesson post. Saving replaces the Review and the Trade's Mistakes at once.
 */
export function TradeReviewPanel({ tradeId }: { tradeId: string }) {
  const review = useTradeReview(tradeId);
  const active = useMistakes(false);

  if (review.error || active.error) {
    return <Alert type="error" role="alert" showIcon title={problem(review.error ?? active.error)} />;
  }
  if (!review.data || !active.data) return <Spin />;

  return (
    <>
      <ReviewImages tradeId={tradeId} />
      <ReviewForm tradeId={tradeId} review={review.data} mistakes={pickerMistakes(active.data, review.data.mistakes)} />
    </>
  );
}
