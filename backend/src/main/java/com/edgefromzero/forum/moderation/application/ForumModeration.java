package com.edgefromzero.forum.moderation.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.forum.history.application.EditHistory;
import com.edgefromzero.forum.reply.application.ReplyErrorCode;
import com.edgefromzero.forum.reply.application.ReplyStore;
import com.edgefromzero.forum.reply.domain.Reply;
import com.edgefromzero.forum.reply.domain.ReplyStatus;
import com.edgefromzero.forum.thread.application.ThreadErrorCode;
import com.edgefromzero.forum.thread.application.ThreadStore;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadStatus;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-08's operations that other forum features call as well, without a permission check of their own: the lock (CMS-08's
 * subscriber locks a Discussion thread on unpublish and unlocks it on republish, actor {@code system}), hide and restore
 * of a Thread or Reply (FRM-12's report decisions and automatic hide) and their deletion (FRM-12's {@code DELETE}). The endpoints reach them through
 * {@link ModerateThreads}, which checks {@code FORUM_MODERATE}. Each change writes one audit entry in the same transaction;
 * a lock that changes nothing writes nothing.
 */
@Service
public class ForumModeration {

    static final String LOCKED = "thread.locked";
    static final String UNLOCKED = "thread.unlocked";
    static final String THREAD_HIDDEN = "thread.hidden";
    static final String THREAD_RESTORED = "thread.restored";
    static final String REPLY_HIDDEN = "reply.hidden";
    static final String REPLY_RESTORED = "reply.restored";
    static final String THREAD_DELETED = "thread.deleted";
    static final String REPLY_DELETED = "reply.deleted";

    static final int REASON_MIN = 3;
    static final int REASON_MAX = 300;

    private final ThreadStore threads;
    private final ReplyStore replies;
    private final ModerationAudit audit;
    private final EditHistory history;
    private final Clock clock;

    public ForumModeration(
            ThreadStore threads, ReplyStore replies, ModerationAudit audit, EditHistory history, Clock clock) {
        this.threads = threads;
        this.replies = replies;
        this.audit = audit;
        this.history = history;
        this.clock = clock;
    }

    /**
     * Locks ({@code locked} true) or unlocks a Thread of any status: a locked Thread takes Replies from holders of
     * {@code FORUM_MODERATE} only (FRM-04's check). Audit {@code thread.locked} or {@code thread.unlocked}; nothing when
     * the Thread already was so. An unknown or deleted Thread is {@code 404 THREAD_NOT_FOUND}.
     */
    @Transactional
    public Thread lock(UUID threadId, boolean locked, ModerationActor actor) {
        var thread = threads.lockById(threadId).orElseThrow(ForumModeration::threadNotFound);
        var now = clock.instant();
        if (thread.lock(locked, now)) {
            threads.updateModeration(thread, actor.rowActor());
            audit.record(
                    actor,
                    locked ? LOCKED : UNLOCKED,
                    ModerationAudit.THREAD,
                    thread.id(),
                    Map.of("locked", !locked),
                    Map.of("locked", locked),
                    now);
        }
        return thread;
    }

    /** Hides a Thread or a Reply ({@link #hideThread}, {@link #hideReply}). */
    @Transactional
    public void hide(ModerationTarget target, @Nullable String reason, ModerationActor actor) {
        switch (target.kind()) {
            case THREAD -> hideThread(target.id(), reason, actor);
            case REPLY -> hideReply(target.id(), reason, actor);
        }
    }

    /** Restores a Thread or a Reply ({@link #restoreThread}, {@link #restoreReply}). */
    @Transactional
    public void restore(ModerationTarget target, ModerationActor actor) {
        switch (target.kind()) {
            case THREAD -> restoreThread(target.id(), actor);
            case REPLY -> restoreReply(target.id(), actor);
        }
    }

    /**
     * Soft-deletes a Thread or a Reply (FRM-12's {@code DELETE} decision): a Thread leaves every read with its Replies; a
     * Reply keeps its number, loses its body and its revisions (FRM-09, as an author's deletion), leaves the reply count
     * and stops being the accepted answer. Audit
     * {@code thread.deleted} or {@code reply.deleted} ({@code before {status}}, {@code after {deleted: true}}). An unknown
     * or already deleted target is {@code 404 THREAD_NOT_FOUND} or {@code 404 REPLY_NOT_FOUND}.
     */
    @Transactional
    public void delete(ModerationTarget target, ModerationActor actor) {
        switch (target.kind()) {
            case THREAD -> deleteThread(target.id(), actor);
            case REPLY -> deleteReply(target.id(), actor);
        }
    }

    private void deleteThread(UUID threadId, ModerationActor actor) {
        var thread = threads.lockById(threadId).orElseThrow(ForumModeration::threadNotFound);
        var now = clock.instant();
        if (!threads.markDeleted(thread.id(), now, actor.rowActor())) {
            throw threadNotFound();
        }
        audit.record(
                actor,
                THREAD_DELETED,
                ModerationAudit.THREAD,
                thread.id(),
                Map.of("status", thread.activity().status().name()),
                Map.of("deleted", true),
                now);
    }

    private void deleteReply(UUID replyId, ModerationActor actor) {
        var thread = threadOf(replyId);
        var reply = existing(replyId);
        var status = reply.status();
        var now = clock.instant();
        if (!reply.deleteByModerator(now) || !replies.markDeleted(reply, actor.rowActor())) {
            throw replyNotFound();
        }
        history.forgetReply(reply.id());
        thread.clearAcceptedAnswer(reply.id());
        recount(thread);
        audit.record(
                actor,
                REPLY_DELETED,
                ModerationAudit.REPLY,
                reply.id(),
                Map.of("status", status.name()),
                Map.of("deleted", true),
                now);
    }

    /**
     * A {@code VISIBLE} Thread becomes {@code HIDDEN}: it leaves every public read, its Replies with it. Another status is
     * {@code 409 ALREADY_HIDDEN}; {@code reason} (3–300 characters, optional) goes into the audit entry only.
     */
    @Transactional
    public Thread hideThread(UUID threadId, @Nullable String reason, ModerationActor actor) {
        var note = reason(reason);
        var thread = threads.lockById(threadId).orElseThrow(ForumModeration::threadNotFound);
        var now = clock.instant();
        if (!thread.hide(now)) {
            throw alreadyHidden();
        }
        threads.updateModeration(thread, actor.rowActor());
        audit.record(
                actor,
                THREAD_HIDDEN,
                ModerationAudit.THREAD,
                thread.id(),
                Map.of("status", ThreadStatus.VISIBLE.name()),
                hiddenAfter(note),
                now);
        return thread;
    }

    /** A {@code HIDDEN} Thread becomes {@code VISIBLE}; another status is {@code 409 NOT_HIDDEN}. */
    @Transactional
    public Thread restoreThread(UUID threadId, ModerationActor actor) {
        var thread = threads.lockById(threadId).orElseThrow(ForumModeration::threadNotFound);
        var now = clock.instant();
        if (!thread.restore(now)) {
            throw notHidden();
        }
        threads.updateModeration(thread, actor.rowActor());
        audit.record(
                actor,
                THREAD_RESTORED,
                ModerationAudit.THREAD,
                thread.id(),
                Map.of("status", ThreadStatus.HIDDEN.name()),
                Map.of("status", ThreadStatus.VISIBLE.name()),
                now);
        return thread;
    }

    /**
     * A {@code VISIBLE} Reply becomes {@code HIDDEN}; under the Thread's row lock the reply count is taken again and, when
     * it was the accepted answer, the answer is forgotten (FRM-03's {@code clearAcceptedAnswer}, decision 46). Another
     * status is {@code 409 ALREADY_HIDDEN}; an unknown or deleted Reply {@code 404 REPLY_NOT_FOUND}.
     */
    @Transactional
    public Reply hideReply(UUID replyId, @Nullable String reason, ModerationActor actor) {
        var note = reason(reason);
        var thread = threadOf(replyId);
        var reply = existing(replyId);
        var now = clock.instant();
        if (!reply.hide(now)) {
            throw alreadyHidden();
        }
        replies.updateStatus(reply, actor.rowActor());
        thread.clearAcceptedAnswer(reply.id());
        recount(thread);
        audit.record(
                actor,
                REPLY_HIDDEN,
                ModerationAudit.REPLY,
                reply.id(),
                Map.of("status", ReplyStatus.VISIBLE.name()),
                hiddenAfter(note),
                now);
        return reply;
    }

    /**
     * A {@code HIDDEN} Reply becomes {@code VISIBLE} and counts again; an accepted answer is not set back. Another status
     * is {@code 409 NOT_HIDDEN}.
     */
    @Transactional
    public Reply restoreReply(UUID replyId, ModerationActor actor) {
        var thread = threadOf(replyId);
        var reply = existing(replyId);
        var now = clock.instant();
        if (!reply.restore(now)) {
            throw notHidden();
        }
        replies.updateStatus(reply, actor.rowActor());
        recount(thread);
        audit.record(
                actor,
                REPLY_RESTORED,
                ModerationAudit.REPLY,
                reply.id(),
                Map.of("status", ReplyStatus.HIDDEN.name()),
                Map.of("status", ReplyStatus.VISIBLE.name()),
                now);
        return reply;
    }

    /** The Reply's Thread, its row locked: every change of a Reply's status and of the count runs under this lock. */
    private Thread threadOf(UUID replyId) {
        var reply = existing(replyId);
        return threads.lockById(reply.threadId()).orElseThrow(ForumModeration::replyNotFound);
    }

    private Reply existing(UUID replyId) {
        return replies.findById(replyId).filter(reply -> !reply.deleted()).orElseThrow(ForumModeration::replyNotFound);
    }

    private void recount(Thread thread) {
        thread.repliesChanged(replies.countShown(thread.id()), thread.activity().lastReplyAt());
        threads.updateReplies(thread);
    }

    /** The reason as stored: trimmed, null when absent; 3–300 characters otherwise ({@code 400 VALIDATION_FAILED}). */
    static String reason(@Nullable String reason) {
        if (reason == null) {
            return null;
        }
        var trimmed = reason.strip();
        if (trimmed.length() < REASON_MIN || trimmed.length() > REASON_MAX) {
            throw new BusinessException(
                    CommonErrorCode.VALIDATION_FAILED, "reason must be 3 to 300 characters when given.");
        }
        return trimmed;
    }

    private static Map<String, Object> hiddenAfter(@Nullable String reason) {
        var after = new LinkedHashMap<String, Object>();
        after.put("status", ThreadStatus.HIDDEN.name());
        if (reason != null) {
            after.put("reason", reason);
        }
        return after;
    }

    private static BusinessException threadNotFound() {
        return new BusinessException(ThreadErrorCode.THREAD_NOT_FOUND, "Thread not found.");
    }

    private static BusinessException replyNotFound() {
        return new BusinessException(ReplyErrorCode.REPLY_NOT_FOUND, "Reply not found.");
    }

    private static BusinessException alreadyHidden() {
        return new BusinessException(ModerationErrorCode.ALREADY_HIDDEN, "Only visible content can be hidden.");
    }

    private static BusinessException notHidden() {
        return new BusinessException(ModerationErrorCode.NOT_HIDDEN, "Only hidden content can be restored.");
    }
}
