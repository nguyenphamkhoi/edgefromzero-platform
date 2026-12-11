import { Tag } from 'antd';
import { STATUS_COLORS, STATUS_LABELS, type IssueStatus } from '../types';

/** The status chip of an issue: Draft, Sending or Sent. */
export function IssueStatusTag({ status }: { status: IssueStatus }) {
  return <Tag color={STATUS_COLORS[status]}>{STATUS_LABELS[status]}</Tag>;
}
