package com.edgefromzero.forum.report.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.forum.ForumModuleConfig;
import com.edgefromzero.forum.moderation.application.ForumModeration;
import com.edgefromzero.forum.moderation.application.ModerationActor;
import com.edgefromzero.forum.moderation.application.ModerationTarget;
import com.edgefromzero.forum.reply.application.ReplyStore;
import com.edgefromzero.forum.report.domain.ReportDecision;
import com.edgefromzero.forum.report.domain.ReportRejectedException;
import com.edgefromzero.forum.report.domain.ReportTargetType;
import com.edgefromzero.forum.thread.application.ThreadStore;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-12: a holder of {@code FORUM_MODERATE} (which needs {@code mfa: true}) decides a reported target. The decision
 * closes every open Report of the target with one conditional {@code UPDATE} (Phase 2 decision 20), so of two Moderators
 * deciding at once one wins and the other gets {@code 409 REPORTS_ALREADY_DECIDED}; then it acts through FRM-08's
 * operations: {@code DISMISS} restores the target only when one of the closed Reports hid it and it is still hidden,
 * {@code HIDE} hides it (nothing more when it already is), {@code DELETE} soft-deletes it, {@code MUTE_AUTHOR} hides it
 * after checking the author's active Mute (the Moderator mutes through identity's endpoint first). It publishes
 * {@code forum.report.decided} and writes the audit entry {@code report.decided}.
 */
@Service
public class DecideReports {

    private final ReportStore reports;
    private final ThreadStore threads;
    private final ReplyStore replies;
    private final MemberDirectory members;
    private final ForumModeration moderation;
    private final OutboxPublisher outbox;
    private final ReportAudit audit;
    private final Clock clock;

    public DecideReports(
            ReportStore reports,
            ThreadStore threads,
            ReplyStore replies,
            MemberDirectory members,
            ForumModeration moderation,
            OutboxPublisher outbox,
            ReportAudit audit,
            Clock clock) {
        this.reports = reports;
        this.threads = threads;
        this.replies = replies;
        this.members = members;
        this.moderation = moderation;
        this.outbox = outbox;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * Decides the target's open Reports. Checks in this order: a Ban request with {@code DISMISS}
     * ({@code 400 VALIDATION_FAILED}), a target never reported ({@code 404 NOT_FOUND}), the decision against the target
     * ({@code 409 DECISION_NOT_ALLOWED}), the author's Mute for {@code MUTE_AUTHOR} ({@code 409 AUTHOR_NOT_MUTED}), open
     * Reports left ({@code 409 REPORTS_ALREADY_DECIDED}).
     */
    @PreAuthorize("hasAuthority('FORUM_MODERATE')")
    @Transactional
    public DecisionResult decideReports(
            ModerationActor actor,
            ReportTargetType targetType,
            UUID targetId,
            ReportDecision decision,
            boolean banRequest) {
        try {
            decision.checkBanRequest(banRequest);
        } catch (ReportRejectedException rejected) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, rejected.getMessage());
        }
        if (!reports.anyFor(targetType, targetId)) {
            throw new BusinessException(CommonErrorCode.NOT_FOUND, "This target has no reports.");
        }
        lockThread(targetType, targetId);
        var subject = subject(targetType, targetId);
        try {
            decision.checkTarget(targetType, banRequest, subject.authorId() != null, subject.discussion());
        } catch (ReportRejectedException rejected) {
            throw new BusinessException(ReportErrorCode.DECISION_NOT_ALLOWED, rejected.getMessage());
        }
        if (decision == ReportDecision.MUTE_AUTHOR) {
            requireMuted(subject.authorId());
        }
        var now = clock.instant();
        var closed = reports.closeOpen(targetType, targetId, decision, actor.id(), now);
        if (closed.isEmpty()) {
            throw new BusinessException(
                    ReportErrorCode.REPORTS_ALREADY_DECIDED, "Another Moderator already decided these reports.");
        }
        apply(decision, targetType, targetId, subject, closed, actor);
        var reporterIds = closed.stream()
                .map(ReportStore.ClosedReport::reporterId)
                .distinct()
                .sorted()
                .toList();
        outbox.publish(
                ForumModuleConfig.SCHEMA,
                ReportEvents.DECIDED,
                ReportEvents.VERSION,
                new ReportEvents.ReportDecided(
                        targetType, targetId, decision.outcome(), banRequest, reporterIds, actor.id()));
        var after = new LinkedHashMap<String, Object>();
        after.put("decision", decision.name());
        after.put("banRequested", banRequest);
        after.put("closedReports", closed.size());
        audit.decided(actor, targetType, targetId, after, now);
        return new DecisionResult(decision, closed.size());
    }

    /** The Thread row of a Thread or Reply, locked until the decision ends, so moderation acts on a stable state. */
    private void lockThread(ReportTargetType targetType, UUID targetId) {
        switch (targetType) {
            case THREAD -> threads.lockById(targetId);
            case REPLY -> replies.findById(targetId).ifPresent(reply -> threads.lockById(reply.threadId()));
            case MEMBER -> {
                // A Member target changes nothing in the forum: the closing UPDATE is the only write.
            }
        }
    }

    private Subject subject(ReportTargetType targetType, UUID targetId) {
        if (targetType == ReportTargetType.MEMBER) {
            return new Subject(targetId, false, Shown.GONE);
        }
        return reports.content(targetType, targetId)
                .map(content -> new Subject(content.authorId(), content.discussion(), shown(content)))
                .orElse(new Subject(null, false, Shown.GONE));
    }

    private static Shown shown(ReportStore.ReportedContent content) {
        if (content.deleted() || content.threadDeleted()) {
            return Shown.GONE;
        }
        return switch (content.status()) {
            case "VISIBLE" -> Shown.VISIBLE;
            case "HIDDEN" -> Shown.HIDDEN;
            default -> Shown.OTHER;
        };
    }

    private void requireMuted(@Nullable UUID authorId) {
        var author = authorId == null ? null : members.find(Set.of(authorId)).get(authorId);
        if (author == null || !author.muted()) {
            throw new BusinessException(
                    ReportErrorCode.AUTHOR_NOT_MUTED, "Mute the author first, then decide the reports.");
        }
    }

    private void apply(
            ReportDecision decision,
            ReportTargetType targetType,
            UUID targetId,
            Subject subject,
            List<ReportStore.ClosedReport> closed,
            ModerationActor actor) {
        if (targetType == ReportTargetType.MEMBER) {
            return;
        }
        var target = targetType == ReportTargetType.THREAD
                ? ModerationTarget.thread(targetId)
                : ModerationTarget.reply(targetId);
        switch (decision) {
            case DISMISS -> {
                if (subject.shown() == Shown.HIDDEN && closed.stream().anyMatch(ReportStore.ClosedReport::hidTarget)) {
                    moderation.restore(target, actor);
                }
            }
            case HIDE, MUTE_AUTHOR -> {
                if (subject.shown() == Shown.VISIBLE) {
                    moderation.hide(target, null, actor);
                }
            }
            case DELETE -> {
                if (subject.shown() != Shown.GONE) {
                    moderation.delete(target, actor);
                }
            }
        }
    }

    /** Where the target stands for the decision: shown, hidden, another status, or gone (deleted, unknown, a Member). */
    private enum Shown {
        VISIBLE,
        HIDDEN,
        OTHER,
        GONE
    }

    /** The target's author (null for a system Thread), whether it is a Discussion thread, and where it stands. */
    private record Subject(@Nullable UUID authorId, boolean discussion, Shown shown) {}
}
