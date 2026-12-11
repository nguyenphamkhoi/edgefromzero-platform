import { Button, Space, Typography } from 'antd';
import { useState } from 'react';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { useChartReaderStatus, useReadTradeImage } from '../api';
import { READER_UNAVAILABLE, readingSummary } from '../reading';
import type { ApplyReading } from '../readingTarget';

/**
 * JRN-07: reads one screenshot file and hands the values to the open form, which fills only its empty fields. Disabled,
 * with the reason, when the server has no chart reader.
 */
export function ReadFromImageButton({
  imageId,
  label,
  onRead,
}: {
  imageId: string;
  label: string;
  onRead: ApplyReading;
}) {
  const status = useChartReaderStatus();
  const read = useReadTradeImage();
  const [summary, setSummary] = useState<string | null>(null);
  const unavailable = status.data?.available === false;

  function start() {
    setSummary(null);
    read.mutate(imageId, { onSuccess: (reading) => setSummary(readingSummary(onRead(reading.fields))) });
  }

  return (
    <Space direction="vertical" size={2}>
      <Button
        size="small"
        onClick={start}
        loading={read.isPending}
        disabled={unavailable || status.isPending}
        aria-label={`Read from image: ${label}`}
      >
        Read from image
      </Button>
      {unavailable && <Typography.Text type="secondary">{READER_UNAVAILABLE}</Typography.Text>}
      {read.error && (
        <Typography.Text type="danger" role="alert">
          {read.error instanceof ApiError ? errorMessage(read.error.code) : errorMessage(undefined)}
        </Typography.Text>
      )}
      {summary && (
        <Typography.Text type="secondary" role="status">
          {summary}
        </Typography.Text>
      )}
    </Space>
  );
}
