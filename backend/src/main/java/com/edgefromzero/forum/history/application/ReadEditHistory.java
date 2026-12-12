package com.edgefromzero.forum.history.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.forum.history.domain.Revision;
import com.edgefromzero.forum.reply.application.ReplyErrorCode;
import com.edgefromzero.forum.reply.application.ReplyStore;
import com.edgefromzero.forum.thread.application.ForumActor;
import com.edgefromzero.forum.thread.application.ThreadAuthor;
import com.edgefromzero.forum.thread.application.ThreadErrorCode;
import com.edgefromzero.forum.thread.application.ThreadStore;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-09: the author of a post and a holder of {@code FORUM_MODERATE} read its edit history, newest first, 20 to a page by
 * default. Anyone else gets the same {@code 404} as for an unknown post; a deleted Reply has no history. A hidden post
 * keeps its history; a post that waits for approval (FRM-14) shows its history to its author only. A page costs one post read, one page query, one count and one {@code MemberDirectory} call.
 */
@Service
public class ReadEditHistory {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 50;

    private final RevisionStore revisions;
    private final ThreadStore threads;
    private final ReplyStore replies;
    private final MemberDirectory members;

    public ReadEditHistory(RevisionStore revisions, ThreadStore threads, ReplyStore replies, MemberDirectory members) {
        this.revisions = revisions;
        this.threads = threads;
        this.replies = replies;
        this.members = members;
    }

    /** The first post's history; {@code 404 THREAD_NOT_FOUND} for an unknown Thread and for anyone but its author. */
    @Transactional(readOnly = true)
    public ForumRevisionPage listThreadRevisions(ForumActor actor, long number, int page, int size) {
        checkPaging(page, size);
        var thread = threads.findByNumber(number)
                .filter(found -> mayRead(actor, found.authorId(), found.pending()))
                .orElseThrow(ReadEditHistory::threadNotFound);
        return page(
                revisions.pageOfFirstPost(thread.id(), page, size),
                page,
                size,
                revisions.countOfFirstPost(thread.id()));
    }

    /**
     * A Reply's history; {@code 404 THREAD_NOT_FOUND} for an unknown Thread, {@code 404 REPLY_NOT_FOUND} for an unknown
     * or deleted Reply and for anyone but its author.
     */
    @Transactional(readOnly = true)
    public ForumRevisionPage listReplyRevisions(ForumActor actor, long number, int replyNumber, int page, int size) {
        checkPaging(page, size);
        var thread = threads.findByNumber(number).orElseThrow(ReadEditHistory::threadNotFound);
        var reply = replies.findByNumber(thread.id(), replyNumber)
                .filter(found -> !found.deleted())
                .filter(found -> mayRead(actor, found.authorId(), found.pending()))
                .orElseThrow(() -> new BusinessException(ReplyErrorCode.REPLY_NOT_FOUND, "Reply not found."));
        return page(revisions.pageOfReply(reply.id(), page, size), page, size, revisions.countOfReply(reply.id()));
    }

    /**
     * The author always; a Moderator unless the post waits for approval (FRM-14: a pending post is its author's alone
     * outside the Moderation queue).
     */
    private static boolean mayRead(ForumActor actor, UUID authorId, boolean pending) {
        return actor.id().equals(authorId) || (actor.moderator() && !pending);
    }

    private ForumRevisionPage page(List<Revision> rows, int page, int size, long total) {
        var ids = rows.stream().map(Revision::editedBy).collect(Collectors.toSet());
        Map<UUID, MemberDirectory.Member> editors = ids.isEmpty() ? Map.of() : members.find(ids);
        var items = rows.stream()
                .map(row -> new ForumRevisionView(
                        row.revision(),
                        row.title(),
                        row.bodyHtml(),
                        editor(editors.get(row.editedBy())),
                        row.editedAt()))
                .toList();
        return new ForumRevisionPage(items, page, size, total);
    }

    private static ThreadAuthor editor(MemberDirectory.Member member) {
        if (member == null) {
            return null;
        }
        return new ThreadAuthor(
                member.id(), member.handle(), member.displayName(), member.avatarUrl(), member.trustLevel());
    }

    private static void checkPaging(int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "page must be 0 or more and size 1 to 50.");
        }
    }

    private static BusinessException threadNotFound() {
        return new BusinessException(ThreadErrorCode.THREAD_NOT_FOUND, "Thread not found.");
    }
}
