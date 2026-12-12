import { Alert, Table, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { Link } from 'react-router-dom';
import { ApiError } from '../../../../shared/api/ApiError';
import { errorMessage } from '../../../../shared/api/errorMessages';
import { Can } from '../../../../shared/auth/Can';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { useSitePages } from '../api';
import type { SitePageListItem } from '../types';

const columns: ColumnsType<SitePageListItem> = [
  {
    title: 'Page',
    dataIndex: 'title',
    render: (title: string, row) => <Link to={`/admin/pages/${row.slug}`}>{title}</Link>,
  },
  { title: 'Address', dataIndex: 'slug', render: (slug: string) => `/${slug}/` },
  { title: 'Last edit', dataIndex: 'updatedAt', render: (value: string) => new Date(value).toLocaleString() },
];

function SitePagesContent() {
  const { data, isFetching, isError, error } = useSitePages();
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
  return <Table rowKey="slug" columns={columns} dataSource={data ?? []} loading={isFetching} pagination={false} />;
}

/** `/admin/pages` (CMS-18): the About, Privacy policy and Terms pages; a save is live at once. */
export function SitePagesPage() {
  usePageTitle('Pages');
  return (
    <div style={{ maxWidth: 880 }}>
      <Typography.Title level={2}>Pages</Typography.Title>
      <Can perm="SITE_SETTINGS" fallback={<Alert type="warning" showIcon title="You may not edit the site pages." />}>
        <SitePagesContent />
      </Can>
    </div>
  );
}
