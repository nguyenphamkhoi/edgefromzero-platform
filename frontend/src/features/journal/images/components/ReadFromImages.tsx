import { Space, Typography } from 'antd';
import { useTradeImages } from '../api';
import type { ApplyReading } from '../readingTarget';
import { STAGE_LABELS } from '../types';
import { ReadFromImageButton } from './ReadFromImageButton';

/**
 * JRN-07: the Trade's screenshot files, each with "Read from image", for a form shown in a dialog over the Screenshots
 * panel (the open dialog). Shows nothing when the Trade has no file.
 */
export function ReadFromImages({ tradeId, onRead }: { tradeId: string; onRead: ApplyReading }) {
  const { data } = useTradeImages(tradeId);
  const files = Array.isArray(data) ? data.filter((image) => image.kind === 'FILE') : [];
  if (files.length === 0) return null;
  return (
    <section aria-label="Read from a screenshot" style={{ marginBottom: 16 }}>
      <Typography.Text strong>Read from a screenshot</Typography.Text>
      <Space direction="vertical" size="small" style={{ width: '100%', marginTop: 4 }}>
        {files.map((image) => {
          const label = image.caption ?? `${STAGE_LABELS[image.stage]} screenshot`;
          return (
            <Space key={image.id} align="start" wrap>
              <Typography.Text>{label}</Typography.Text>
              <ReadFromImageButton imageId={image.id} label={label} onRead={onRead} />
            </Space>
          );
        })}
      </Space>
    </section>
  );
}
