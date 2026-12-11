import { Spin, Typography } from 'antd';
import { useJournalImage } from '../api';
import type { TradeImage } from '../types';

/** One private screenshot, loaded as a blob through the API client (never an `<img src>` pointing at the API). */
export function JournalImageView({ image, alt }: { image: TradeImage; alt: string }) {
  const { url, isError } = useJournalImage(image);
  if (isError) return <Typography.Text type="secondary">The image could not be loaded.</Typography.Text>;
  if (!url) return <Spin size="small" />;
  return (
    <a href={url} target="_blank" rel="noopener noreferrer">
      <img src={url} alt={alt} style={{ maxWidth: '100%', maxHeight: 240, display: 'block' }} />
    </a>
  );
}
