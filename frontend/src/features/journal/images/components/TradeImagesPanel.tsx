import { Alert, Button, Card, Progress, Space, Spin, Typography, Upload } from 'antd';
import { useState, type ClipboardEvent } from 'react';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { ConfirmDialog } from '../../components/ConfirmDialog';
import { useDeleteTradeImage, useJournalStorage, useTradeImages } from '../api';
import { useReadingTarget, type ApplyReading } from '../readingTarget';
import { LIMITS } from '../schemas';
import { formatMegabytes, STAGE_LABELS, STAGES, type ImageStage, type TradeImage } from '../types';
import { AddFileDialog, AddLinkDialog, EditImageDialog } from './ImageDialogs';
import { JournalImageView } from './JournalImageView';
import { ReadFromImageButton } from './ReadFromImageButton';

const ACCEPTED = ['image/png', 'image/jpeg'];

type Dialog =
  | { kind: 'file'; file: File }
  | { kind: 'link' }
  | { kind: 'edit'; image: TradeImage }
  | { kind: 'delete'; image: TradeImage }
  | null;

function UsageMeter() {
  const { data } = useJournalStorage();
  if (!data) return null;
  const percent = data.quotaBytes > 0 ? Math.min(100, (data.usedBytes / data.quotaBytes) * 100) : 0;
  const label = `${formatMegabytes(data.usedBytes)} of ${formatMegabytes(data.quotaBytes)}`;
  return (
    <div style={{ maxWidth: 320 }}>
      <Typography.Text type="secondary">Storage used: {label}</Typography.Text>
      <Progress percent={percent} showInfo={false} size="small" aria-label={`Storage used: ${label}`} />
    </div>
  );
}

interface ImageCardProps {
  image: TradeImage;
  onEdit: () => void;
  onDelete: () => void;
  /** JRN-07: set while a form of the Trade is open; a file then offers "Read from image". */
  onRead: ApplyReading | null;
}

function ImageCard({ image, onEdit, onDelete, onRead }: ImageCardProps) {
  const label = image.caption ?? `${STAGE_LABELS[image.stage]} screenshot`;
  return (
    <Card
      size="small"
      style={{ width: 280 }}
      actions={[
        <Button key="edit" type="link" onClick={onEdit} aria-label={`Edit ${label}`}>
          Edit
        </Button>,
        <Button key="delete" type="link" danger onClick={onDelete} aria-label={`Delete ${label}`}>
          Delete
        </Button>,
      ]}
    >
      {image.kind === 'LINK' && image.externalUrl ? (
        <a href={image.externalUrl} target="_blank" rel="noopener noreferrer">
          TradingView snapshot
        </a>
      ) : (
        <JournalImageView image={image} alt={label} />
      )}
      {image.caption && <Typography.Paragraph style={{ margin: '8px 0 0' }}>{image.caption}</Typography.Paragraph>}
      {onRead && image.kind === 'FILE' && (
        <div style={{ marginTop: 8 }}>
          <ReadFromImageButton imageId={image.id} label={label} onRead={onRead} />
        </div>
      )}
    </Card>
  );
}

/** The first PNG or JPEG of a paste, or null. */
function pastedImage(event: ClipboardEvent<HTMLElement>): File | null {
  for (const item of Array.from(event.clipboardData.items)) {
    if (item.kind === 'file' && ACCEPTED.includes(item.type)) {
      const file = item.getAsFile();
      if (file) return file;
    }
  }
  return null;
}

/**
 * JRN-06: a Trade's screenshots grouped by stage. A file is picked, dropped or pasted (the panel listens for a paste and
 * asks for the stage, the last one preselected); a TradingView snapshot link is stored and shown as a link only. Private
 * files load as blobs through the API client. The usage meter shows the member's storage against the quota. JRN-07: while a
 * form of the Trade is open, each file offers "Read from image", whose values fill that form's empty fields.
 */
export function TradeImagesPanel({ tradeId }: { tradeId: string }) {
  const { data: images, isPending, error } = useTradeImages(tradeId);
  const remove = useDeleteTradeImage(tradeId);
  const onRead = useReadingTarget(tradeId);
  const [dialog, setDialog] = useState<Dialog>(null);
  const [lastStage, setLastStage] = useState<ImageStage>('AT_ENTRY');
  const [refused, setRefused] = useState<string | null>(null);

  const full = (images?.length ?? 0) >= LIMITS.perTrade;

  function offer(file: File) {
    if (!ACCEPTED.includes(file.type)) {
      setRefused('Only PNG and JPEG images can be added.');
    } else if (file.size > LIMITS.fileMaxBytes) {
      setRefused(errorMessage('IMAGE_TOO_LARGE'));
    } else if (full) {
      setRefused(errorMessage('TRADE_IMAGE_LIMIT'));
    } else {
      setRefused(null);
      setDialog({ kind: 'file', file });
    }
  }

  function onPaste(event: ClipboardEvent<HTMLElement>) {
    if (dialog) return;
    const file = pastedImage(event);
    if (!file) return;
    event.preventDefault();
    offer(file);
  }

  function added(stage: ImageStage) {
    setLastStage(stage);
    setDialog(null);
  }

  function close() {
    remove.reset();
    setDialog(null);
  }

  if (error) {
    return (
      <Alert
        type="error"
        role="alert"
        showIcon
        title={error instanceof ApiError ? error.message : errorMessage(undefined)}
      />
    );
  }
  if (isPending) return <Spin />;

  return (
    <section aria-label="Screenshots" tabIndex={0} onPaste={onPaste} style={{ outline: 'none' }}>
      <Space direction="vertical" size="large" style={{ width: '100%' }}>
        <UsageMeter />
        {refused && (
          <Alert type="error" role="alert" showIcon title={refused} closable onClose={() => setRefused(null)} />
        )}
        <Upload.Dragger
          accept={ACCEPTED.join(',')}
          multiple={false}
          showUploadList={false}
          disabled={full}
          beforeUpload={(file) => {
            offer(file);
            return Upload.LIST_IGNORE;
          }}
        >
          <Typography.Paragraph style={{ margin: 0 }}>
            Drop a PNG or JPEG here, click to choose a file, or paste a screenshot (Ctrl+V) while this panel is
            selected.
          </Typography.Paragraph>
          <Typography.Text type="secondary">
            At most {LIMITS.perTrade} images per trade, 10 MB each. Only you can see them.
          </Typography.Text>
        </Upload.Dragger>
        <Space wrap>
          <Button onClick={() => setDialog({ kind: 'link' })} disabled={full}>
            Add TradingView link
          </Button>
          {full && <Typography.Text type="secondary">{errorMessage('TRADE_IMAGE_LIMIT')}</Typography.Text>}
        </Space>

        {images.length === 0 && <Typography.Text type="secondary">No screenshots yet.</Typography.Text>}
        {STAGES.map((stage) => {
          const ofStage = images.filter((image) => image.stage === stage);
          if (ofStage.length === 0) return null;
          return (
            <div key={stage}>
              <Typography.Title level={5}>{STAGE_LABELS[stage]}</Typography.Title>
              <Space wrap align="start">
                {ofStage.map((image) => (
                  <ImageCard
                    key={image.id}
                    image={image}
                    onEdit={() => setDialog({ kind: 'edit', image })}
                    onDelete={() => setDialog({ kind: 'delete', image })}
                    onRead={onRead}
                  />
                ))}
              </Space>
            </div>
          );
        })}
      </Space>

      {dialog?.kind === 'file' && (
        <AddFileDialog tradeId={tradeId} file={dialog.file} stage={lastStage} onDone={added} onClose={close} />
      )}
      {dialog?.kind === 'link' && <AddLinkDialog tradeId={tradeId} stage={lastStage} onDone={added} onClose={close} />}
      {dialog?.kind === 'edit' && <EditImageDialog tradeId={tradeId} image={dialog.image} onClose={close} />}
      <ConfirmDialog
        title="Delete screenshot"
        okText="Delete"
        open={dialog?.kind === 'delete'}
        pending={remove.isPending}
        error={remove.error}
        onConfirm={() => {
          if (dialog?.kind === 'delete') remove.mutate(dialog.image.id, { onSuccess: close });
        }}
        onCancel={close}
      >
        <Typography.Paragraph>Delete this screenshot? This cannot be undone.</Typography.Paragraph>
      </ConfirmDialog>
    </section>
  );
}
