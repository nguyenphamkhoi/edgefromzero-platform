import { Alert, Button, Checkbox, Pagination, Space, Spin, Typography } from 'antd';
import { useState } from 'react';
import { usePageTitle } from '../../../shared/hooks/usePageTitle';
import { useMarkAllNotificationsRead, useMyNotifications } from '../api';
import { NotificationItem } from '../components/NotificationItem';

export const PAGE_SIZE = 20;

/** `/account/notifications`: the member's notifications, newest first, with the unread filter and "Mark all as read". */
export function NotificationsPage() {
  usePageTitle('Notifications');
  const [page, setPage] = useState(0);
  const [unreadOnly, setUnreadOnly] = useState(false);
  const { data, isPending, isError } = useMyNotifications({ page, size: PAGE_SIZE, unreadOnly });
  const markAll = useMarkAllNotificationsRead();
  const items = data?.items ?? [];
  const total = data?.total ?? 0;

  return (
    <>
      <Typography.Title level={2}>Notifications</Typography.Title>
      <Space style={{ marginBottom: 16 }} wrap>
        <Checkbox
          checked={unreadOnly}
          onChange={(e) => {
            setUnreadOnly(e.target.checked);
            setPage(0);
          }}
        >
          Unread only
        </Checkbox>
        <Button
          // Back to the first page: with the unread filter, the later pages are empty afterwards.
          onClick={() => markAll.mutate(undefined, { onSuccess: () => setPage(0) })}
          loading={markAll.isPending}
        >
          Mark all as read
        </Button>
      </Space>
      {markAll.isError && <Alert type="error" showIcon message={markAll.error.message} style={{ marginBottom: 16 }} />}
      {isError && (
        <Alert type="error" showIcon message="Your notifications could not be loaded." style={{ marginBottom: 16 }} />
      )}
      {isPending && <Spin />}
      {data && items.length === 0 && (
        <Typography.Paragraph type="secondary">
          {unreadOnly ? 'No unread notifications.' : 'No notifications yet.'}
        </Typography.Paragraph>
      )}
      <ul style={{ listStyle: 'none', margin: 0, padding: 0, maxWidth: 720 }}>
        {items.map((n) => (
          <li key={n.id} style={{ borderBottom: '1px solid #f0f0f0' }}>
            <NotificationItem notification={n} />
          </li>
        ))}
      </ul>
      {total > PAGE_SIZE && (
        <Pagination
          style={{ marginTop: 16 }}
          current={page + 1}
          pageSize={PAGE_SIZE}
          total={total}
          showSizeChanger={false}
          onChange={(next) => setPage(next - 1)}
        />
      )}
    </>
  );
}
