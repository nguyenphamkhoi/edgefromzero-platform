package com.edgefromzero.forum.report.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.RateLimitedException;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.forum.ForumModuleConfig;
import com.edgefromzero.forum.moderation.application.ForumModeration;
import com.edgefromzero.forum.moderation.application.ModerationActor;
import com.edgefromzero.forum.moderation.application.ModerationTarget;
import com.edgefromzero.forum.reply.application.ReplyStore;
import com.edgefromzero.forum.reply.domain.ReplyStatus;
import com.edgefromzero.forum.report.domain.AutoHide;
import com.edgefromzero.forum.report.domain.ReportLimit;
import com.edgefromzero.forum.report.domain.ReportReason;
import com.edgefromzero.forum.report.domain.ReportRejectedException;
import com.edgefromzero.forum.report.domain.ReportTargetType;
import com.edgefromzero.forum.report.domain.ReportText;
import com.edgefromzero.forum.thread.application.ThreadStore;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadStatus;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-12: a Member reports a visible Thread, a visible Reply of a visible Thread, or a live Member. A Mute does not stop
 * reporting. One open Report per reporter and target; at most 10 Reports an hour, counted from the member's own rows.
 * A Thread or Reply is reported under its Thread's row lock, so concurrent Reports count each other: once
 * {@link AutoHide#THRESHOLD} open Reports come from Trust level {@link AutoHide#MIN_TRUST_LEVEL} or more, FRM-08's hide
 * runs with actor {@code system} and reason {@code reports}, and the Report is marked as the one that hid the target.
 * Each Report publishes {@code forum.report.created}.
 */
@Service
public class FileReports {

    private final ReportStore reports;
    private final ThreadStore threads;
    private final ReplyStore replies;
    private final MemberDirectory members;
    private final ForumModeration moderation;
    private final OutboxPublisher outbox;
    private final Clock clock;

    public FileReports(
            ReportStore reports,
            ThreadStore threads,
            ReplyStore replies,
            MemberDirectory members,
            ForumModeration moderation,
            OutboxPublisher outbox,
            Clock clock) {
        this.reports = reports;
        this.threads = threads;
        this.replies = replies;
        this.members = members;
        this.moderation = moderation;
        this.outbox = outbox;
        this.clock = clock;
    }

    /**
     * Files a Report and answers its id. Checks in this order: the text ({@code 400 VALIDATION_FAILED}), the hourly limit
     * ({@code 429 RATE_LIMITED}), the target ({@code 404 NOT_FOUND} when absent, deleted, hidden or not visible), the
     * reporter's own content or self ({@code 409 REPORT_OWN_TARGET}), an open Report of theirs on it
     * ({@code 409 REPORT_ALREADY_OPEN}).
     */
    @PreAuthorize("hasAuthority('FORUM_PARTICIPATE')")
    @Transactional
    public UUID reportContent(
            UUID reporterId, ReportTargetType targetType, UUID targetId, ReportReason reason, @Nullable String text) {
        var checkedText = text(reason, text);
        var now = clock.instant();
        limit(reporterId, now);
        var author = authorOfVisible(targetType, targetId).orElseThrow(FileReports::notFound);
        if (reporterId.equals(author.id())) {
            throw new BusinessException(
                    ReportErrorCode.REPORT_OWN_TARGET, "You cannot report your own content or yourself.");
        }
        var id = Ids.newId();
        var inserted = reports.insert(
                new ReportStore.NewReport(id, targetType, targetId, reporterId, reason, checkedText, now));
        if (!inserted) {
            throw new BusinessException(
                    ReportErrorCode.REPORT_ALREADY_OPEN, "You already reported this; a Moderator will look at it.");
        }
        var hidden = autoHide(targetType, targetId, id);
        outbox.publish(
                ForumModuleConfig.SCHEMA,
                ReportEvents.CREATED,
                ReportEvents.VERSION,
                new ReportEvents.ReportCreated(id, targetType, targetId, hidden));
        return id;
    }

    private static String text(ReportReason reason, @Nullable String text) {
        try {
            return ReportText.of(reason, text);
        } catch (ReportRejectedException rejected) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, rejected.getMessage());
        }
    }

    private void limit(UUID reporterId, Instant now) {
        var filed = reports.filedSince(reporterId, ReportLimit.windowStart(now));
        if (filed.count() >= ReportLimit.MAX_PER_HOUR) {
            throw new RateLimitedException(ReportLimit.retryAfterSeconds(filed.count(), filed.oldest(), now));
        }
    }

    /**
     * The author of a target the reporter can see (a system Thread has none: an empty {@link Author}); a Thread or Reply
     * is read under its Thread's row lock.
     */
    private Optional<Author> authorOfVisible(ReportTargetType targetType, UUID targetId) {
        return switch (targetType) {
            case THREAD ->
                threads.lockById(targetId).filter(FileReports::visible).map(t -> new Author(t.authorId()));
            case REPLY ->
                replies.findById(targetId)
                        .filter(r -> !r.deleted() && r.status() == ReplyStatus.VISIBLE)
                        .filter(r -> threads.lockById(r.threadId())
                                .filter(FileReports::visible)
                                .isPresent())
                        .map(r -> new Author(r.authorId()));
            case MEMBER ->
                Optional.ofNullable(members.find(Set.of(targetId)).get(targetId))
                        .map(m -> new Author(m.id()));
        };
    }

    private boolean autoHide(ReportTargetType targetType, UUID targetId, UUID reportId) {
        if (targetType == ReportTargetType.MEMBER) {
            return false;
        }
        var trusted = Members.find(members, reports.openReporters(targetType, targetId)).values().stream()
                .filter(member -> AutoHide.trusted(member.trustLevel()))
                .count();
        if (!AutoHide.hides(targetType, trusted)) {
            return false;
        }
        var target = targetType == ReportTargetType.THREAD
                ? ModerationTarget.thread(targetId)
                : ModerationTarget.reply(targetId);
        moderation.hide(target, AutoHide.REASON, ModerationActor.system());
        reports.markHidTarget(reportId);
        return true;
    }

    private static boolean visible(Thread thread) {
        return thread.activity().status() == ThreadStatus.VISIBLE;
    }

    private static BusinessException notFound() {
        return new BusinessException(CommonErrorCode.NOT_FOUND, "There is nothing to report here.");
    }

    /** The author of a target; {@code id} null for a system Thread. */
    private record Author(@Nullable UUID id) {}
}
