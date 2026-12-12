package com.edgefromzero.forum.reply.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.forum.reaction.application.PostReactions;
import com.edgefromzero.forum.reply.domain.Reply;
import com.edgefromzero.forum.thread.application.ReadThreads;
import com.edgefromzero.forum.thread.application.ThreadErrorCode;
import com.edgefromzero.forum.thread.application.ThreadStore;
import com.edgefromzero.forum.thread.domain.ThreadStatus;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-04: every visitor reads a visible Thread's Replies by number, 20 to a page by default: hidden ones left out, deleted
 * ones as placeholders. A page costs one Thread read, one page query (the answered numbers joined in), one count and one
 * {@code MemberDirectory} call, plus the Reactions of the page's Replies not deleted (FRM-06): one grouped count and, for a
 * signed-in viewer, one query for their own.
 */
@Service
public class ReadReplies {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 50;

    private final ReplyStore replies;
    private final ThreadStore threads;
    private final MemberDirectory members;
    private final PostReactions reactions;

    public ReadReplies(ReplyStore replies, ThreadStore threads, MemberDirectory members, PostReactions reactions) {
        this.replies = replies;
        this.threads = threads;
        this.members = members;
        this.reactions = reactions;
    }

    /**
     * {@code page} from 0, {@code size} 1–50; an unknown or hidden Thread is {@code 404 THREAD_NOT_FOUND}.
     * {@code viewerId} (null for a guest) fills the {@code mine} of the Reactions.
     */
    @Transactional(readOnly = true)
    public ReplyPage listReplies(long threadNumber, int page, int size, @Nullable UUID viewerId) {
        return listReplies(threadNumber, page, size, viewerId, false);
    }

    /**
     * As {@link #listReplies(long, int, int, UUID)}; a caller holding {@code FORUM_MODERATE} ({@code moderator}) also
     * reads a hidden Thread's Replies and the hidden Replies, flagged {@code hidden} (FRM-08). The signed-in
     * {@code viewerId} also reads their own Replies that wait for approval, flagged {@code pending}, and the Replies of
     * their own pending Thread (FRM-14).
     */
    @Transactional(readOnly = true)
    public ReplyPage listReplies(long threadNumber, int page, int size, @Nullable UUID viewerId, boolean moderator) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "page must be 0 or more and size 1 to 50.");
        }
        var thread = (moderator
                        ? threads.findByNumber(threadNumber)
                                .filter(found -> found.activity().status() != ThreadStatus.PENDING_APPROVAL)
                        : threads.findVisibleByNumber(threadNumber))
                .or(() -> ReadThreads.ownPending(threads, threadNumber, viewerId))
                .orElseThrow(() -> new BusinessException(ThreadErrorCode.THREAD_NOT_FOUND, "Thread not found."));
        var found = viewerId != null
                ? replies.listShownTo(thread.id(), moderator, viewerId, page, size)
                : moderator
                        ? replies.listWithHidden(thread.id(), page, size)
                        : replies.listVisible(thread.id(), page, size);
        var authors = ReplyViews.authorsOf(members, found);
        var reacted = reactions.ofReplies(
                found.stream().filter(reply -> !reply.deleted()).map(Reply::id).toList(), viewerId);
        var items = found.stream()
                .map(reply -> ReplyViews.view(reply, authors, reacted))
                .toList();
        var total = viewerId != null
                ? replies.countShownTo(thread.id(), moderator, viewerId)
                : moderator ? replies.countWithHidden(thread.id()) : replies.countVisible(thread.id());
        return new ReplyPage(items, page, size, total);
    }
}
