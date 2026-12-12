import { HistoryDialog, type HistoryDialogProps } from '../../features/forum/components/HistoryDialog';
import { ModeratorMenu, type ModeratorMenuProps } from '../../features/forum/moderation/components/ModeratorMenu';
import { ReplyModeration, type ReplyModerationProps } from '../../features/forum/moderation/components/ReplyModeration';
import { ReplyComposer, type ReplyComposerProps } from '../../features/forum/components/ReplyComposer';
import { ReplyEditDialog, type ReplyEditDialogProps } from '../../features/forum/components/ReplyEditDialog';
import { ThreadEditDialog } from '../../features/forum/components/ThreadEditDialog';
import { NewThreadPage } from '../../features/forum/pages/NewThreadPage';
import type { ThreadView } from '../../features/forum/types';

type ForumWriteProps =
  | { page: 'new' }
  | { page: 'edit'; thread: ThreadView; onClose: (saved?: ThreadView) => void }
  | ({ page: 'reply' } & ReplyComposerProps)
  | ({ page: 'edit-reply' } & ReplyEditDialogProps)
  | ({ page: 'moderate' } & ModeratorMenuProps)
  | ({ page: 'moderate-reply' } & ReplyModerationProps)
  | ({ page: 'history' } & HistoryDialogProps);

// Route group `forum-write` (FRM-03, FRM-04, FRM-08, FRM-09): the composer, the thread edit dialog, the reply composer, the
// reply edit dialog, the moderation tools and the edit history dialog, with the forum editor behind LazyRichTextEditor. The public thread page loads it on demand, so the public chunk
// never reaches the editor.
export default function ForumWriteGroup(props: ForumWriteProps) {
  switch (props.page) {
    case 'edit':
      return <ThreadEditDialog thread={props.thread} onClose={props.onClose} />;
    case 'reply':
      return <ReplyComposer {...props} />;
    case 'edit-reply':
      return <ReplyEditDialog thread={props.thread} reply={props.reply} onClose={props.onClose} />;
    case 'moderate':
      return <ModeratorMenu thread={props.thread} />;
    case 'moderate-reply':
      return <ReplyModeration thread={props.thread} reply={props.reply} />;
    case 'history':
      return <HistoryDialog thread={props.thread} replyNumber={props.replyNumber} onClose={props.onClose} />;
    default:
      return <NewThreadPage />;
  }
}
