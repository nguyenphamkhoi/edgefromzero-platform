import { Alert, Table, Tag, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { Link } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { useEmailTemplates } from '../api';
import type { EmailTemplateListItem } from '../types';

const columns: ColumnsType<EmailTemplateListItem> = [
  {
    title: 'Code',
    dataIndex: 'code',
    render: (code: string) => <Link to={`/admin/email-templates/${encodeURIComponent(code)}`}>{code}</Link>,
  },
  { title: 'Subject', dataIndex: 'subject' },
  {
    title: 'Edited',
    dataIndex: 'edited',
    render: (edited: boolean) => (edited ? <Tag color="blue">Edited</Tag> : <Tag>Default</Tag>),
  },
  { title: 'Last change', dataIndex: 'updatedAt', render: (value: string) => new Date(value).toLocaleString() },
];

function EmailTemplatesContent() {
  const { data, isFetching, isError, error } = useEmailTemplates();
  if (isError) {
    return (
      <Alert
        type="error"
        role="alert"
        showIcon
        title={error instanceof ApiError ? error.message : errorMessage(undefined)}
      />
    );
  }
  return <Table rowKey="code" columns={columns} dataSource={data ?? []} loading={isFetching} pagination={false} />;
}

/** `/admin/email-templates` (NTF-08): every email template, whether it differs from its default text, its last change. */
export function EmailTemplatesPage() {
  usePageTitle('Email templates');
  return (
    <div style={{ maxWidth: 1000 }}>
      <Typography.Title level={2}>Email templates</Typography.Title>
      <Can
        perm="TEMPLATE_EDIT"
        fallback={<Alert type="warning" showIcon title="You may not edit the email templates." />}
      >
        <EmailTemplatesContent />
      </Can>
    </div>
  );
}
