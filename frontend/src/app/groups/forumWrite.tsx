import { ThreadEditDialog } from '../../features/forum/components/ThreadEditDialog';
import { NewThreadPage } from '../../features/forum/pages/NewThreadPage';
import type { ThreadView } from '../../features/forum/types';

type ForumWriteProps = { page: 'new' } | { page: 'edit'; thread: ThreadView; onClose: (saved?: ThreadView) => void };

// Route group `forum-write` (FRM-03): the composer and the thread edit dialog, with the forum editor behind
// LazyRichTextEditor. The public thread page loads it on demand, so the public chunk never reaches the editor.
export default function ForumWriteGroup(props: ForumWriteProps) {
  if (props.page === 'edit') return <ThreadEditDialog thread={props.thread} onClose={props.onClose} />;
  return <NewThreadPage />;
}
