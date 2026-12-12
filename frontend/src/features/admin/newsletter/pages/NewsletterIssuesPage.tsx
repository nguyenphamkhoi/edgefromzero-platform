import { Alert, Button, Select, Space, Table, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { useNewsletterIssues } from '../api';
import { IssueProgress } from '../components/IssueProgress';
import { IssueStatusTag } from '../components/IssueStatusTag';
import {
  ISSUE_STATUSES,
  localTime,
  STATUS_LABELS,
  type IssueStatus,
  type NewsletterIssueListItem,
  type NewsletterIssueQuery,
} from '../types';

const PAGE_SIZE = 20;

const columns: ColumnsType<NewsletterIssueListItem> = [
  {
    title: 'Subject',
    dataIndex: 'subject',
    render: (subject: string, row) => <Link to={`/admin/newsletter/${row.id}`}>{subject}</Link>,
  },
  { title: 'Status', dataIndex: 'status', render: (status: IssueStatus) => <IssueStatusTag status={status} /> },
  {
    title: 'Progress',
    key: 'progress',
    render: (_: unknown, row) =>
      row.status === 'DRAFT' ? null : <IssueProgress sentCount={row.sentCount} recipientCount={row.recipientCount} />,
  },
  { title: 'Created', dataIndex: 'createdAt', render: (value: string) => localTime(value) },
];

function NewsletterIssuesContent() {
  const navigate = useNavigate();
  const [status, setStatus] = useState<IssueStatus | undefined>();
  const [page, setPage] = useState(0);
  const query: NewsletterIssueQuery = { status, page, size: PAGE_SIZE };
  const { data, isFetching, isError, error } = useNewsletterIssues(query);

  return (
    <>
      <Space wrap style={{ marginBottom: 16 }}>
        <Button type="primary" onClick={() => navigate('/admin/newsletter/new')}>
          New issue
        </Button>
        <Link to="/admin/newsletter/import">Import from Kit</Link>
        <label htmlFor="newsletter-status-filter">Status</label>
        <Select
          id="newsletter-status-filter"
          allowClear
          placeholder="All issues"
          style={{ width: 160 }}
          value={status}
          onChange={(value: IssueStatus | undefined) => {
            setStatus(value);
            setPage(0);
          }}
          options={ISSUE_STATUSES.map((s) => ({ value: s, label: STATUS_LABELS[s] }))}
        />
      </Space>
      {isError && (
        <Alert
          type="error"
          role="alert"
          showIcon
          title={error instanceof ApiError ? error.message : errorMessage(undefined)}
          style={{ marginBottom: 16 }}
        />
      )}
      <Table<NewsletterIssueListItem>
        rowKey="id"
        columns={columns}
        dataSource={data?.items ?? []}
        loading={isFetching}
        locale={{ emptyText: 'No issues yet.' }}
        pagination={{
          current: page + 1,
          pageSize: PAGE_SIZE,
          total: data?.total ?? 0,
          showSizeChanger: false,
          onChange: (next) => setPage(next - 1),
        }}
      />
    </>
  );
}

/** `/admin/newsletter` (NTF-07): the issues and the archive of sent ones, newest first. */
export function NewsletterIssuesPage() {
  usePageTitle('Newsletter');
  return (
    <div style={{ maxWidth: 1000 }}>
      <Typography.Title level={2}>Newsletter</Typography.Title>
      <Can perm="NEWSLETTER_SEND" fallback={<Alert type="warning" showIcon title="You may not send the newsletter." />}>
        <NewsletterIssuesContent />
      </Can>
    </div>
  );
}
