package com.edgefromzero.forum.thread.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.forum.ForumModuleConfig;
import com.edgefromzero.forum.category.application.CategoryStore;
import com.edgefromzero.forum.category.domain.Category;
import com.edgefromzero.forum.reply.application.ReplyErrorCode;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-07: in a Q&amp;A Category the Thread's author, or a holder of {@code FORUM_MODERATE}, marks one shown Reply as the
 * Accepted answer, changes it and clears it. A locked Thread still takes one (a lock stops new Replies only); a system
 * Thread (no author) takes one from Moderators only; a muted Member gets {@code 403 MEMBER_MUTED}. Every change runs under
 * the Thread's row lock, so an accept and a concurrent accept, deletion or Reply end with one accepted Reply. A change to
 * a new Reply publishes {@code forum.answer.accepted} in the same transaction unless the Member who accepts wrote it; a
 * Moderator's change on another member's (or a system) Thread writes the audit entry {@code thread.answer-changed}.
 */
@Service
public class AcceptAnswers {

    static final String TARGET = "thread";
    static final String ANSWER_CHANGED = "thread.answer-changed";
    static final String REPLY_NUMBER = "replyNumber";

    private final ThreadStore threads;
    private final CategoryStore categories;
    private final AcceptedAnswerStore answers;
    private final AcceptedAnswerViews views;
    private final ForumWriters writers;
    private final OutboxPublisher outbox;
    private final AuditRecorder audit;
    private final Clock clock;

    public AcceptAnswers(
            ThreadStore threads,
            CategoryStore categories,
            AcceptedAnswerStore answers,
            AcceptedAnswerViews views,
            ForumWriters writers,
            OutboxPublisher outbox,
            AuditRecorder audit,
            Clock clock) {
        this.threads = threads;
        this.categories = categories;
        this.answers = answers;
        this.views = views;
        this.writers = writers;
        this.outbox = outbox;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * Marks the Reply {@code replyNumber} of the Thread as its Accepted answer, replacing an earlier one; accepting the
     * same Reply again changes nothing. A Reply that is unknown, deleted, hidden or pending, and the first post (it is no
     * Reply, so any number below 1), answer {@code 404 REPLY_NOT_FOUND}.
     */
    @PreAuthorize("hasAnyAuthority('FORUM_PARTICIPATE', 'FORUM_MODERATE')")
    @Transactional
    public ThreadView acceptAnswer(ForumActor actor, long number, int replyNumber) {
        var writer = writers.checkMayWrite(actor.id());
        var thread = threads.lockVisibleByNumber(number).orElseThrow(AcceptAnswers::threadNotFound);
        var category = markable(actor, thread);
        var reply = shownReply(thread, replyNumber);
        var previous = thread.acceptedReplyId();
        if (thread.acceptAnswer(reply.id())) {
            threads.updateReplies(thread);
            if (!actor.id().equals(reply.authorId())) {
                outbox.publish(
                        ForumModuleConfig.SCHEMA,
                        AnswerEvents.ACCEPTED,
                        AnswerEvents.VERSION,
                        new AnswerEvents.AnswerAccepted(
                                thread.id(), reply.id(), reply.number(), reply.authorId(), actor.id()));
            }
            auditIfModerated(actor, writer, thread, numberOf(previous), reply.number());
        }
        return views.full(thread, category, actor.id());
    }

    /** Clears the Thread's Accepted answer; nothing changes (and nothing is recorded) when none is set. No event. */
    @PreAuthorize("hasAnyAuthority('FORUM_PARTICIPATE', 'FORUM_MODERATE')")
    @Transactional
    public void clearAcceptedAnswer(ForumActor actor, long number) {
        var writer = writers.checkMayWrite(actor.id());
        var thread = threads.lockVisibleByNumber(number).orElseThrow(AcceptAnswers::threadNotFound);
        markable(actor, thread);
        var previous = thread.acceptedReplyId();
        if (thread.clearAcceptedAnswer()) {
            threads.updateReplies(thread);
            auditIfModerated(actor, writer, thread, numberOf(previous), null);
        }
    }

    /**
     * The Thread's Category when {@code actor} may mark its answer: the Thread's author or a Moderator
     * ({@code 403 FORBIDDEN} otherwise, decision 51), in a Category in Q&amp;A mode ({@code 409 NOT_A_QA_CATEGORY}).
     */
    private Category markable(ForumActor actor, Thread thread) {
        if (!actor.moderator() && !actor.id().equals(thread.authorId())) {
            throw new BusinessException(
                    CommonErrorCode.FORBIDDEN, "Only the thread's author or a moderator can mark the answer.");
        }
        var category = categories.findById(thread.categoryId()).orElseThrow();
        if (!category.details().qaMode()) {
            throw new BusinessException(
                    AcceptedAnswerErrorCode.NOT_A_QA_CATEGORY, "Answers are accepted in Q&A categories only.");
        }
        return category;
    }

    private AcceptedAnswerStore.AnswerReply shownReply(Thread thread, int replyNumber) {
        if (replyNumber < 1) {
            throw replyNotFound();
        }
        return answers.findByNumber(thread.id(), replyNumber)
                .filter(found -> found.threadId().equals(thread.id()) && found.shown())
                .orElseThrow(AcceptAnswers::replyNotFound);
    }

    private Integer numberOf(UUID replyId) {
        return replyId == null
                ? null
                : answers.findById(replyId)
                        .map(AcceptedAnswerStore.AnswerReply::number)
                        .orElse(null);
    }

    private void auditIfModerated(
            ForumActor actor, MemberDirectory.Member writer, Thread thread, Integer before, Integer after) {
        if (actor.id().equals(thread.authorId())) {
            return;
        }
        audit.record(
                ForumModuleConfig.SCHEMA,
                new AuditEntry(
                        actor.id(),
                        writer.handle(),
                        ANSWER_CHANGED,
                        TARGET,
                        thread.id().toString(),
                        actor.ip(),
                        before == null ? null : Map.of(REPLY_NUMBER, before),
                        after == null ? null : Map.of(REPLY_NUMBER, after),
                        clock.instant()));
    }

    private static BusinessException threadNotFound() {
        return new BusinessException(ThreadErrorCode.THREAD_NOT_FOUND, "Thread not found.");
    }

    private static BusinessException replyNotFound() {
        return new BusinessException(ReplyErrorCode.REPLY_NOT_FOUND, "Reply not found.");
    }
}
