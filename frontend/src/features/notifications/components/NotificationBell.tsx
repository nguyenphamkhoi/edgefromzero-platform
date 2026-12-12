import { Alert, Badge, Button, Typography } from 'antd';
import { useEffect, useId, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { useAuthStore } from '../../../shared/auth/authStore';
import { useMarkAllNotificationsRead, useMyNotifications, useUnreadNotificationCount } from '../api';
import { NotificationItem } from './NotificationItem';

/** The bell's menu shows the latest rows; the page has the rest. */
export const BELL_LATEST = 10;

function BellIcon() {
  return (
    <svg
      width="20"
      height="20"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      aria-hidden="true"
    >
      <path d="M18 8a6 6 0 1 0-12 0c0 7-3 9-3 9h18s-3-2-3-9" strokeLinecap="round" strokeLinejoin="round" />
      <path d="M13.73 21a2 2 0 0 1-3.46 0" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  );
}

function BellMenu({ id, count, onClose }: { id: string; count: number; onClose: () => void }) {
  const { data, isError } = useMyNotifications({ page: 0, size: BELL_LATEST });
  const markAll = useMarkAllNotificationsRead();
  const items = data?.items ?? [];

  return (
    <div
      id={id}
      role="region"
      aria-label="Notifications"
      style={{
        position: 'absolute',
        top: '100%',
        right: 0,
        zIndex: 1050,
        width: 360,
        maxWidth: '90vw',
        background: '#fff',
        borderRadius: 8,
        boxShadow: '0 6px 16px rgba(0, 0, 0, 0.12)',
        lineHeight: 1.5,
        color: 'rgba(0, 0, 0, 0.88)',
      }}
    >
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '8px 12px' }}>
        <Typography.Text strong>Notifications</Typography.Text>
        <Button
          size="small"
          type="link"
          disabled={count === 0}
          loading={markAll.isPending}
          onClick={() => markAll.mutate()}
        >
          Mark all as read
        </Button>
      </div>
      {(isError || markAll.isError) && (
        <Alert type="error" showIcon message="Notifications could not be loaded or updated." style={{ margin: 8 }} />
      )}
      {data && items.length === 0 && (
        <Typography.Paragraph type="secondary" style={{ padding: '8px 12px', margin: 0 }}>
          No notifications yet.
        </Typography.Paragraph>
      )}
      <ul style={{ listStyle: 'none', margin: 0, padding: 0, maxHeight: 400, overflowY: 'auto' }}>
        {items.map((n) => (
          <li key={n.id}>
            <NotificationItem notification={n} onOpen={onClose} />
          </li>
        ))}
      </ul>
      <div style={{ padding: '8px 12px', borderTop: '1px solid #f0f0f0', textAlign: 'center' }}>
        <Link to="/account/notifications" onClick={onClose}>
          See all
        </Link>
      </div>
    </div>
  );
}

/**
 * The header bell of a signed-in member (NTF-01): the unread count (polled every 60 s while the tab is visible, "99+"
 * above 99) and a disclosure menu with the latest rows. Escape or a click outside closes the menu; Escape returns the
 * focus to the bell. A guest sees nothing and nothing is polled.
 */
export function NotificationBell() {
  const signedIn = useAuthStore((s) => s.user !== null);
  const [open, setOpen] = useState(false);
  const menuId = useId();
  const wrapper = useRef<HTMLDivElement>(null);
  const button = useRef<HTMLButtonElement>(null);
  const { data: count = 0 } = useUnreadNotificationCount(signedIn);

  useEffect(() => {
    if (!open) return;
    function onKey(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        setOpen(false);
        button.current?.focus();
      }
    }
    function onPointer(event: MouseEvent) {
      if (wrapper.current && !wrapper.current.contains(event.target as Node)) setOpen(false);
    }
    document.addEventListener('keydown', onKey);
    document.addEventListener('mousedown', onPointer);
    return () => {
      document.removeEventListener('keydown', onKey);
      document.removeEventListener('mousedown', onPointer);
    };
  }, [open]);

  if (!signedIn) return null;

  const label = count > 0 ? `Notifications, ${count > 99 ? 'more than 99' : count} unread` : 'Notifications';
  return (
    <div ref={wrapper} style={{ position: 'relative', display: 'inline-flex', alignItems: 'center' }}>
      <Badge count={count} overflowCount={99} size="small">
        <Button
          ref={button}
          type="text"
          aria-label={label}
          aria-expanded={open}
          aria-controls={open ? menuId : undefined}
          icon={<BellIcon />}
          style={{ color: 'inherit' }}
          onClick={() => setOpen((o) => !o)}
        />
      </Badge>
      {open && <BellMenu id={menuId} count={count} onClose={() => setOpen(false)} />}
    </div>
  );
}
