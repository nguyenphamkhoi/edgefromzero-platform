import { Radio, Spin, Typography } from 'antd';
import { useState } from 'react';
import { useTradeImages } from '../../images/api';
import { JournalImageView } from '../../images/components/JournalImageView';
import { STAGE_LABELS, type ImageStage, type TradeImage } from '../../images/types';

const SIDES: readonly ImageStage[] = ['AT_ENTRY', 'AT_EXIT'];

function StageImage({ stage, images }: { stage: ImageStage; images: TradeImage[] }) {
  const [chosen, setChosen] = useState(0);
  const label = STAGE_LABELS[stage];
  const image = images[Math.min(chosen, images.length - 1)];
  return (
    <figure aria-label={label} style={{ margin: 0, minWidth: 0 }}>
      <Typography.Title level={5}>{label}</Typography.Title>
      {images.length > 1 && (
        <Radio.Group
          aria-label={`${label} screenshot`}
          name={`review-image-${stage}`}
          size="small"
          optionType="button"
          style={{ marginBottom: 8 }}
          value={chosen}
          onChange={(event) => setChosen(event.target.value as number)}
          options={images.map((_, index) => ({ value: index, label: String(index + 1) }))}
        />
      )}
      {!image ? (
        <Typography.Text type="secondary">No screenshot at this stage.</Typography.Text>
      ) : image.kind === 'FILE' ? (
        <JournalImageView image={image} alt={image.caption ?? `${label} screenshot`} />
      ) : (
        <a href={image.externalUrl ?? undefined} target="_blank" rel="noopener noreferrer">
          TradingView snapshot
        </a>
      )}
      {image?.caption && <figcaption>{image.caption}</figcaption>}
    </figure>
  );
}

/**
 * JRN-08: the entry and exit screenshots side by side above the Review (the first of each stage, a picker when there
 * are more), loaded as blobs as on the Screenshots tab (JRN-06).
 */
export function ReviewImages({ tradeId }: { tradeId: string }) {
  const { data, isPending, isError } = useTradeImages(tradeId);
  if (isError) return null;
  if (isPending) return <Spin size="small" />;
  if (!data.some((image) => SIDES.includes(image.stage))) return null;
  return (
    <section
      aria-label="Entry and exit screenshots"
      style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 16, marginBottom: 24 }}
    >
      {SIDES.map((stage) => (
        <StageImage key={stage} stage={stage} images={data.filter((image) => image.stage === stage)} />
      ))}
    </section>
  );
}
