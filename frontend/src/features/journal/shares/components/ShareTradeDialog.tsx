import { Alert, Button, Checkbox, Form, Modal, Space, Spin, Typography } from 'antd';
import { useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { Link } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { zodResolver } from '../../../../shared/forms/zodResolver';
import { RichTextView } from '../../../../shared/richtext/RichTextView';
import { useTradeImages } from '../../images/api';
import { JournalImageView } from '../../images/components/JournalImageView';
import { STAGE_LABELS } from '../../images/types';
import { useTradePlan } from '../../plan/api';
import { useTradeReview } from '../../review/api';
import type { Trade } from '../../trades/types';
import { useMyShares, usePreviewTradeShare, useShareTrade } from '../api';
import { fieldsWithContent, shareSchema, toShareRequest, type ShareFormValues } from '../schemas';
import { SHARE_FIELD_LABELS, threadPath, type TradeShare, type TradeSharePreview } from '../types';

/** How often, and how many times, the dialog asks whether the forum created the Thread yet. */
const POLL_MS = 2000;
const POLLS = 5;

function problem(error: unknown): string {
  return error instanceof ApiError ? error.message : errorMessage(undefined);
}

/**
 * JRN-15: shares a closed Trade to the forum's "Trade reviews". The owner ticks the texts that have content and the
 * screenshot files, sees the server's exact post ("Preview"), then posts it; the Thread's link appears once the forum
 * created it. Money, sizes, prices and the account never leave the journal.
 */
export function ShareTradeDialog({ trade, onClose }: { trade: Trade; onClose: () => void }) {
  const plan = useTradePlan(trade.id);
  const review = useTradeReview(trade.id);
  const images = useTradeImages(trade.id);
  const preview = usePreviewTradeShare(trade.id);
  const share = useShareTrade(trade.id);
  const [shown, setShown] = useState<TradeSharePreview | null>(null);
  const { control, handleSubmit } = useForm<ShareFormValues>({
    resolver: zodResolver(shareSchema),
    defaultValues: { fields: [], imageIds: [] },
  });

  const loading = plan.isPending || review.isPending || images.isPending;
  const fileImages = (images.data ?? []).filter((image) => image.kind === 'FILE');
  const order = fileImages.map((image) => image.id);
  const fields = fieldsWithContent(plan.data, review.data);

  const showPreview = handleSubmit((form) =>
    preview.mutate(toShareRequest(form, order), { onSuccess: (result) => setShown(result) }),
  );
  const post = handleSubmit((form) => share.mutate(toShareRequest(form, order)));

  if (share.data) {
    return (
      <Modal title="Share to the forum" open onCancel={onClose} footer={<Button onClick={onClose}>Close</Button>}>
        <Posted share={share.data} />
      </Modal>
    );
  }

  return (
    <Modal
      title="Share to the forum"
      open
      width={760}
      onCancel={onClose}
      destroyOnHidden
      footer={
        <Space>
          <Button onClick={onClose}>Cancel</Button>
          <Button onClick={() => void showPreview()} loading={preview.isPending} disabled={loading}>
            Preview
          </Button>
          <Button type="primary" onClick={() => void post()} loading={share.isPending} disabled={shown === null}>
            Post
          </Button>
        </Space>
      }
    >
      {loading ? (
        <Spin />
      ) : (
        <Form layout="vertical" component="div">
          <form noValidate onSubmit={(event) => event.preventDefault()}>
            <Typography.Paragraph>
              Always included: the instrument, the direction, the timeframe and setup when set, the entry and exit days
              and the R-multiple. Never included: money amounts, sizes, prices, stop loss and take profit, your account,
              broker, mistakes and tags.
            </Typography.Paragraph>
            <Form.Item label="Texts to include">
              {fields.length === 0 ? (
                <Typography.Text type="secondary">This trade has no plan or review text to include.</Typography.Text>
              ) : (
                <Controller
                  control={control}
                  name="fields"
                  render={({ field }) => (
                    <Checkbox.Group
                      value={field.value}
                      onChange={(checked) => {
                        setShown(null);
                        field.onChange(checked);
                      }}
                      options={fields.map((value) => ({ value, label: SHARE_FIELD_LABELS[value] }))}
                    />
                  )}
                />
              )}
            </Form.Item>
            <Controller
              control={control}
              name="imageIds"
              render={({ field, fieldState }) => (
                <Form.Item
                  label="Screenshots to include (at most 6)"
                  validateStatus={fieldState.error ? 'error' : undefined}
                  help={fieldState.error?.message}
                >
                  {fileImages.length === 0 ? (
                    <Typography.Text type="secondary">This trade has no uploaded screenshots.</Typography.Text>
                  ) : (
                    <Checkbox.Group
                      value={field.value}
                      onChange={(checked) => {
                        setShown(null);
                        field.onChange(checked);
                      }}
                      options={fileImages.map((image) => ({
                        value: image.id,
                        label: [STAGE_LABELS[image.stage], image.caption].filter(Boolean).join(': '),
                      }))}
                    />
                  )}
                </Form.Item>
              )}
            />
            <Alert
              type="warning"
              showIcon
              title="Free text is posted exactly as you wrote it. Read the preview for anything you do not want to share."
              style={{ marginBottom: 16 }}
            />
            {preview.error && <Alert type="error" role="alert" showIcon title={problem(preview.error)} />}
            {share.error && <Alert type="error" role="alert" showIcon title={problem(share.error)} />}
            {shown && (
              <section aria-label="Preview">
                <Typography.Title level={4}>{shown.title}</Typography.Title>
                <RichTextView html={shown.bodyHtml} />
                {shown.images.map((chosen) => {
                  const image = fileImages.find((candidate) => candidate.id === chosen.imageId);
                  return image ? (
                    <JournalImageView key={image.id} image={image} alt={STAGE_LABELS[image.stage]} />
                  ) : null;
                })}
              </section>
            )}
          </form>
        </Form>
      )}
    </Modal>
  );
}

/** After posting: the Thread's link once the forum created it, asked for a few times. */
function Posted({ share }: { share: TradeShare }) {
  const [deadline] = useState(() => Date.now() + POLL_MS * POLLS);
  const { data, dataUpdatedAt } = useMyShares(0, 20, () => (Date.now() < deadline ? POLL_MS : false));
  const thread = data?.items.find((item) => item.id === share.id)?.thread ?? null;
  const waiting = dataUpdatedAt < deadline;

  if (thread) {
    return (
      <Alert
        type="success"
        showIcon
        title="Your trade is posted."
        description={<Link to={threadPath(thread)}>Open the thread</Link>}
      />
    );
  }
  return (
    <Alert
      type="success"
      showIcon
      title="Your trade is shared."
      description={
        waiting ? (
          'The forum thread appears in a moment.'
        ) : (
          <>
            The thread is not ready yet. Find it later on <Link to="/journal/shares">Shared trades</Link>.
          </>
        )
      }
    />
  );
}
