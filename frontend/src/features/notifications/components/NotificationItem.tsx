import { Typography } from 'antd';
import { useNavigate } from 'react-router-dom';
import { useMarkNotificationRead } from '../api';
import { isSiteLink } from '../link';
import type { Notification } from '../types';

/** The viewer's own time zone. */
function formatTime(iso: string): string {
  return new Date(iso).toLocaleString();
}

interface Props {
  notification: Notification;
  /** Called after the click, before the navigation (the bell closes its menu). */
  onOpen?: () => void;
}

/**
 * One notification as a button: an unread row is marked read (a `404` for a row that is gone only refreshes the lists)
 * and the member follows its site-relative `link`. The title is plain text.
 */
export function NotificationItem({ notification, onOpen }: Props) {
  const navigate = useNavigate();
  const markRead = useMarkNotificationRead();

  function open() {
    if (!notification.read) markRead.mutate(notification.id);
    onOpen?.();
    if (isSiteLink(notification.link)) void navigate(notification.link);
  }

  return (
    <button
      type="button"
      onClick={open}
      data-unread={notification.read ? undefined : 'true'}
      style={{
        display: 'block',
        width: '100%',
        textAlign: 'left',
        padding: '8px 12px',
        border: 0,
        borderLeft: `3px solid ${notification.read ? 'transparent' : '#1677ff'}`,
        background: notification.read ? 'transparent' : '#f0f7ff',
        cursor: 'pointer',
        lineHeight: 1.5,
      }}
    >
      <Typography.Text strong={!notification.read}>{notification.title}</Typography.Text>
      <br />
      <Typography.Text type="secondary" style={{ fontSize: 12 }}>
        {formatTime(notification.createdAt)}
        {notification.read ? '' : ' · Unread'}
      </Typography.Text>
    </button>
  );
}
