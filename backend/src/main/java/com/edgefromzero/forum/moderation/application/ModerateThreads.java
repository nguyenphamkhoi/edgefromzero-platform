package com.edgefromzero.forum.moderation.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.forum.category.application.CategoryErrorCode;
import com.edgefromzero.forum.category.application.CategoryStore;
import com.edgefromzero.forum.reaction.application.PostReactions;
import com.edgefromzero.forum.reply.application.ReplyErrorCode;
import com.edgefromzero.forum.reply.application.ReplyStore;
import com.edgefromzero.forum.reply.application.ReplyView;
import com.edgefromzero.forum.reply.application.ReplyViews;
import com.edgefromzero.forum.reply.domain.Reply;
import com.edgefromzero.forum.thread.application.AcceptedAnswerViews;
import com.edgefromzero.forum.thread.application.ThreadErrorCode;
import com.edgefromzero.forum.thread.application.ThreadStore;
import com.edgefromzero.forum.thread.application.ThreadView;
import com.edgefromzero.forum.thread.domain.Pinned;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-08: a holder of {@code FORUM_MODERATE} (which needs {@code mfa: true}) pins, locks, moves, hides and restores a
 * Thread of any status by its number, and hides or restores one of its Replies. Each change writes one audit entry
 * ({@code thread.pinned}, {@code thread.unpinned}, {@code thread.moved}, and those of {@link ForumModeration}); a pin or
 * lock that changes nothing writes nothing. No event.
 */
@Service
public class ModerateThreads {

    static final String PINNED = "thread.pinned";
    static final String UNPINNED = "thread.unpinned";
    static final String MOVED = "thread.moved";

    private final ThreadStore threads;
    private final ReplyStore replies;
    private final CategoryStore categories;
    private final ForumModeration moderation;
    private final ModerationAudit audit;
    private final MemberDirectory members;
    private final AcceptedAnswerViews threadViews;
    private final PostReactions reactions;
    private final Clock clock;

    public ModerateThreads(
            ThreadStore threads,
            ReplyStore replies,
            CategoryStore categories,
            ForumModeration moderation,
            ModerationAudit audit,
            MemberDirectory members,
            AcceptedAnswerViews threadViews,
            PostReactions reactions,
            Clock clock) {
        this.threads = threads;
        this.replies = replies;
        this.categories = categories;
        this.moderation = moderation;
        this.audit = audit;
        this.members = members;
        this.threadViews = threadViews;
        this.reactions = reactions;
        this.clock = clock;
    }

    /**
     * Pins the Thread at {@code scope}: {@code CATEGORY} on top of its Category's {@code latest} list, {@code GLOBAL} on
     * top of every {@code latest} list; {@code NONE} unpins it.
     */
    @PreAuthorize("hasAuthority('FORUM_MODERATE')")
    @Transactional
    public ThreadView setThreadPin(ModerationActor actor, long number, Pinned scope) {
        var thread = locked(number);
        var before = thread.activity().pinned();
        var now = clock.instant();
        if (thread.pin(scope, now)) {
            threads.updateModeration(thread, actor.rowActor());
            audit.record(
                    actor,
                    scope == Pinned.NONE ? UNPINNED : PINNED,
                    ModerationAudit.THREAD,
                    thread.id(),
                    Map.of("pinned", before.name()),
                    Map.of("pinned", scope.name()),
                    now);
        }
        return view(thread, actor);
    }

    /** Locks or unlocks the Thread ({@link ForumModeration#lock}). */
    @PreAuthorize("hasAuthority('FORUM_MODERATE')")
    @Transactional
    public ThreadView setThreadLock(ModerationActor actor, long number, boolean locked) {
        return view(moderation.lock(found(number).id(), locked, actor), actor);
    }

    /**
     * Moves the Thread to {@code categoryId}. An unknown Category is {@code 404 CATEGORY_NOT_FOUND}; its own Category
     * {@code 409 SAME_CATEGORY}; a move into a System category, or of a Discussion thread out of one,
     * {@code 409 SYSTEM_CATEGORY_PROTECTED}. Category counts follow, being read by query.
     */
    @PreAuthorize("hasAuthority('FORUM_MODERATE')")
    @Transactional
    public ThreadView moveThread(ModerationActor actor, long number, UUID categoryId) {
        var thread = locked(number);
        var target = categories
                .findById(categoryId)
                .orElseThrow(() -> new BusinessException(CategoryErrorCode.CATEGORY_NOT_FOUND, "Category not found."));
        var from = thread.categoryId();
        if (from.equals(target.id())) {
            throw new BusinessException(ModerationErrorCode.SAME_CATEGORY, "The thread is already in this category.");
        }
        if (target.system()) {
            throw new BusinessException(
                    ModerationErrorCode.SYSTEM_CATEGORY_PROTECTED, "Threads cannot be moved into a system category.");
        }
        if (thread.discussion()) {
            throw new BusinessException(
                    ModerationErrorCode.SYSTEM_CATEGORY_PROTECTED, "A blog discussion stays in its system category.");
        }
        var now = clock.instant();
        thread.moveTo(target.id(), now);
        threads.updateModeration(thread, actor.rowActor());
        audit.record(
                actor,
                MOVED,
                ModerationAudit.THREAD,
                thread.id(),
                Map.of("categoryId", from.toString()),
                Map.of("categoryId", target.id().toString()),
                now);
        return view(thread, actor);
    }

    /** Hides the Thread ({@link ForumModeration#hideThread}). */
    @PreAuthorize("hasAuthority('FORUM_MODERATE')")
    @Transactional
    public ThreadView hideThread(ModerationActor actor, long number, @Nullable String reason) {
        return view(moderation.hideThread(found(number).id(), reason, actor), actor);
    }

    /** Restores the Thread ({@link ForumModeration#restoreThread}). */
    @PreAuthorize("hasAuthority('FORUM_MODERATE')")
    @Transactional
    public ThreadView restoreThread(ModerationActor actor, long number) {
        return view(moderation.restoreThread(found(number).id(), actor), actor);
    }

    /** Hides Reply {@code replyNumber} of the Thread ({@link ForumModeration#hideReply}). */
    @PreAuthorize("hasAuthority('FORUM_MODERATE')")
    @Transactional
    public ReplyView hideReply(ModerationActor actor, long number, int replyNumber, @Nullable String reason) {
        return view(moderation.hideReply(reply(number, replyNumber).id(), reason, actor), actor);
    }

    /** Restores Reply {@code replyNumber} of the Thread ({@link ForumModeration#restoreReply}). */
    @PreAuthorize("hasAuthority('FORUM_MODERATE')")
    @Transactional
    public ReplyView restoreReply(ModerationActor actor, long number, int replyNumber) {
        return view(moderation.restoreReply(reply(number, replyNumber).id(), actor), actor);
    }

    /** A Thread that is not deleted, whatever its status ({@code 404 THREAD_NOT_FOUND} otherwise). */
    private Thread found(long number) {
        return threads.findByNumber(number).orElseThrow(ModerateThreads::threadNotFound);
    }

    /** As {@link #found}, its row locked until the transaction ends. */
    private Thread locked(long number) {
        return threads.lockById(found(number).id()).orElseThrow(ModerateThreads::threadNotFound);
    }

    /** A Reply of the Thread that is not deleted ({@code 404 REPLY_NOT_FOUND} otherwise). */
    private Reply reply(long number, int replyNumber) {
        return replies.findByNumber(found(number).id(), replyNumber)
                .filter(reply -> !reply.deleted())
                .orElseThrow(() -> new BusinessException(ReplyErrorCode.REPLY_NOT_FOUND, "Reply not found."));
    }

    private ThreadView view(Thread thread, ModerationActor actor) {
        var category = categories.findById(thread.categoryId()).orElseThrow();
        return threadViews.full(thread, category, actor.id());
    }

    private ReplyView view(Reply reply, ModerationActor actor) {
        var reacted = reactions.ofReplies(List.of(reply.id()), actor.id());
        return ReplyViews.view(reply, ReplyViews.authorsOf(members, List.of(reply)), reacted);
    }

    private static BusinessException threadNotFound() {
        return new BusinessException(ThreadErrorCode.THREAD_NOT_FOUND, "Thread not found.");
    }
}
