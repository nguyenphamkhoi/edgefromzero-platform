import { Tag, Typography } from 'antd';
import { formatInZone } from '../../../../shared/time/zonedTime';
import { jobTone, type JobTone } from '../jobStatus';
import type { DashboardJobStatus } from '../types';
import { DashboardCard } from './DashboardCard';

const TAG: Record<JobTone, { color: string; text: (status: string) => string }> = {
  ok: { color: 'success', text: (s) => s },
  failed: { color: 'error', text: (s) => s },
  unknown: { color: 'default', text: (s) => s },
  stale: { color: 'warning', text: (s) => `${s}, older than 26 hours` },
};

interface JobStatusCardProps {
  title: string;
  job: DashboardJobStatus;
  /** The current time in milliseconds, to judge whether the run is stale. */
  now: number;
  timeZone: string | undefined;
}

/** The last backup or restore test: green ok, red failed, grey unknown, amber when older than 26 hours. */
export function JobStatusCard({ title, job, now, timeZone }: JobStatusCardProps) {
  const tone = jobTone(job, now);
  const tag = TAG[tone];
  return (
    <DashboardCard title={title}>
      <Tag color={tag.color} data-tone={tone}>
        {tag.text(job.status)}
      </Tag>
      {job.at && (
        <Typography.Paragraph type="secondary" style={{ margin: '8px 0 0' }}>
          Last run {formatInZone(job.at, timeZone)}
        </Typography.Paragraph>
      )}
      {job.detail && <Typography.Paragraph style={{ margin: '8px 0 0' }}>{job.detail}</Typography.Paragraph>}
    </DashboardCard>
  );
}
