import { Button, Space, Tag, Typography } from 'antd';
import type { ReactNode } from 'react';
import type { ChartReadValue } from '../types';

interface ReadMarkProps {
  read: ChartReadValue | undefined;
  /** The field's label, for the Confirm button's accessible name. */
  label: string;
  onConfirm: () => void;
  /** The field's own help text, kept under the mark. */
  extra?: ReactNode;
}

/**
 * ADR 0019: the "Read from image — confirm" mark of a field a reading filled, with the text it came from and a Confirm
 * button; without a mark only the field's own help text shows.
 */
export function ReadMark({ read, label, onConfirm, extra }: ReadMarkProps) {
  if (!read) return extra ?? null;
  const sure = Math.round(read.confidence * 100);
  return (
    <>
      <Space size={4} wrap style={{ marginTop: 4 }}>
        <Tag color="gold">Read from image — confirm</Tag>
        <Typography.Text type="secondary">
          {read.sourceText ? `from “${read.sourceText}”, ` : ''}
          {sure}% sure
        </Typography.Text>
        <Button size="small" onClick={onConfirm} aria-label={`Confirm ${label}`}>
          Confirm
        </Button>
      </Space>
      {extra && <div>{extra}</div>}
    </>
  );
}
