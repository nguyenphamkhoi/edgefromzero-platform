import { Badge, Tag } from 'antd';
import { Link } from 'react-router-dom';
import { rowUnreadPath, unreadLabel } from '../readTracking';
import type { ThreadListItem } from '../types';

/**
 * FRM-15: a thread row's unread marker for a signed-in member: "3 new", or a dot for a thread they never opened.
 * Guests (no `readState`) and read threads show nothing.
 */
export function UnreadBadge({ thread }: { thread: ThreadListItem }) {
  const state = thread.readState;
  if (!state) return null;
  if (state.lastReadNumber == null) {
    return (
      <span role="img" aria-label="Not opened yet" title="Not opened yet">
        <Badge color="blue" />
      </span>
    );
  }
  const label = unreadLabel(state.unreadCount);
  return label ? <Tag color="blue">{label}</Tag> : null;
}

/** FRM-15: a thread row's "Jump to first unread" link, for a thread opened before that has Unread Replies. */
export function JumpToUnreadLink({ thread }: { thread: ThreadListItem }) {
  const to = rowUnreadPath(thread.number, thread.slug, thread.readState);
  return to ? <Link to={to}>Jump to first unread</Link> : null;
}
