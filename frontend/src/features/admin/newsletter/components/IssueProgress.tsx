import { Progress, Typography } from 'antd';

interface IssueProgressProps {
  sentCount: number;
  recipientCount: number;
  /** Shown only when given (the issue page); the list shows the sent part alone. */
  failedCount?: number;
}

/** "n of m sent" with a bar, from the issue's counters (NTF-07). */
export function IssueProgress({ sentCount, recipientCount, failedCount }: IssueProgressProps) {
  const percent = recipientCount > 0 ? Math.min(100, Math.round((sentCount / recipientCount) * 100)) : 0;
  const text = `${sentCount} of ${recipientCount} sent`;
  return (
    <div style={{ minWidth: 160 }}>
      <Progress percent={percent} showInfo={false} size="small" aria-label={text} />
      <Typography.Text>{text}</Typography.Text>
      {failedCount !== undefined && (
        <Typography.Text type={failedCount > 0 ? 'danger' : 'secondary'}> · {failedCount} failed</Typography.Text>
      )}
    </div>
  );
}
