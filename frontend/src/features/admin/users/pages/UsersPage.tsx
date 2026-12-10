import { Alert, Button, Form, Input, Select, Table, Tag, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { Can } from '../../../../shared/auth/Can';
import { usePageTitle } from '../../../../shared/hooks/usePageTitle';
import { useUsers } from '../api';
import { formatTime } from '../format';
import { ROLES, SANCTION_FILTERS, STATUSES, type UserListItem, type UserQuery } from '../types';

interface FilterValues {
  q?: string;
  role?: string;
  status?: string;
  sanction?: string;
}

const PAGE_SIZE = 25;

function toQuery(values: FilterValues): UserQuery {
  const q = values.q?.trim();
  return { q: q ? q : undefined, role: values.role, status: values.status, sanction: values.sanction };
}

const columns: ColumnsType<UserListItem> = [
  {
    title: 'Handle',
    dataIndex: 'handle',
    render: (handle: string | undefined, row) => (
      <Link to={`/admin/users/${row.id}`}>{handle ? `@${handle}` : '(deleted)'}</Link>
    ),
  },
  { title: 'Name', dataIndex: 'displayName' },
  { title: 'Email', dataIndex: 'email' },
  {
    title: 'Roles',
    dataIndex: 'roles',
    render: (roles: string[] | undefined) => (roles ?? []).map((role) => <Tag key={role}>{role}</Tag>),
  },
  {
    title: 'Status',
    dataIndex: 'status',
    render: (status: string | undefined, row) => (
      <>
        <Tag>{status}</Tag>
        {row.banned && <Tag color="red">BANNED</Tag>}
        {row.muted && <Tag color="orange">MUTED</Tag>}
      </>
    ),
  },
  { title: 'Joined', dataIndex: 'createdAt', render: (v: string | undefined) => formatTime(v) },
  { title: 'Last login', dataIndex: 'lastLoginAt', render: (v: string | undefined) => formatTime(v) },
];

function UsersContent() {
  const [filters, setFilters] = useState<UserQuery>({});
  const [page, setPage] = useState(0);
  const { data, isFetching, isError } = useUsers({ ...filters, page, size: PAGE_SIZE });

  return (
    <>
      <Form<FilterValues>
        layout="inline"
        noValidate
        style={{ marginBottom: 16, rowGap: 8 }}
        onFinish={(values) => {
          setFilters(toQuery(values));
          setPage(0);
        }}
      >
        <Form.Item
          name="q"
          label="Search"
          rules={[{ min: 2, message: 'Type at least 2 characters.' }]}
          extra="Email, handle or name"
        >
          <Input allowClear />
        </Form.Item>
        <Form.Item name="role" label="Role">
          <Select allowClear style={{ width: 140 }} options={ROLES.map((r) => ({ value: r, label: r }))} />
        </Form.Item>
        <Form.Item name="status" label="Status">
          <Select allowClear style={{ width: 200 }} options={STATUSES.map((s) => ({ value: s, label: s }))} />
        </Form.Item>
        <Form.Item name="sanction" label="Sanction">
          <Select allowClear style={{ width: 120 }} options={SANCTION_FILTERS.map((s) => ({ value: s, label: s }))} />
        </Form.Item>
        <Form.Item>
          <Button type="primary" htmlType="submit">
            Search
          </Button>
        </Form.Item>
      </Form>
      {isError && <Alert type="error" showIcon title="The users could not be loaded." style={{ marginBottom: 16 }} />}
      <Table<UserListItem>
        rowKey="id"
        columns={columns}
        dataSource={data?.items ?? []}
        loading={isFetching}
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

export function UsersPage() {
  usePageTitle('Users');
  return (
    <>
      <Typography.Title level={2}>Users</Typography.Title>
      <Can perm="USER_MANAGE" fallback={<Alert type="warning" showIcon title="You may not manage users." />}>
        <UsersContent />
      </Can>
    </>
  );
}
