import { Button, Space, Typography } from 'antd';
import { useEffect, useRef } from 'react';
import type { PublicPost } from '../types';
import { useReadingProgress } from '../useReadingProgress';

/**
 * The end of a Post's body (CMS-14): for a signed-in Member, a sentinel whose first entry into the viewport marks the
 * Post read (one `PUT` per page view), and a button that marks it read or unread by hand (`aria-pressed` says whether
 * it is read). Once the Member has pressed the button, the sentinel no longer marks: their own choice stands for this
 * page view. Guests see nothing and send nothing. The page renders it with the Post's id as `key`, so another Post is a
 * new page view.
 */
export function ReadMarker({ post }: { post: PublicPost }) {
  const { signedIn, read, loading, saving, setRead } = useReadingProgress(post.id);
  const sentinel = useRef<HTMLDivElement>(null);
  const done = useRef(false);
  const markRead = useRef(setRead);

  useEffect(() => {
    markRead.current = setRead;
  });

  useEffect(() => {
    const target = sentinel.current;
    if (!signedIn || !target || typeof IntersectionObserver === 'undefined') return;
    const observer = new IntersectionObserver((entries) => {
      if (done.current || !entries.some((entry) => entry.isIntersecting)) return;
      done.current = true;
      observer.disconnect();
      markRead.current(true);
    });
    observer.observe(target);
    return () => observer.disconnect();
  }, [signedIn]);

  if (!signedIn) return null;
  return (
    <div style={{ margin: '24px 0' }}>
      <div ref={sentinel} data-testid="read-marker-sentinel" aria-hidden="true" style={{ height: 1 }} />
      <Space>
        {read && (
          <Typography.Text type="success">
            <span aria-hidden="true">✓ </span>Read
          </Typography.Text>
        )}
        <Button
          aria-pressed={read}
          disabled={loading}
          loading={saving}
          onClick={() => {
            done.current = true;
            setRead(!read);
          }}
        >
          {read ? 'Mark as unread' : 'Mark as read'}
        </Button>
      </Space>
    </div>
  );
}
