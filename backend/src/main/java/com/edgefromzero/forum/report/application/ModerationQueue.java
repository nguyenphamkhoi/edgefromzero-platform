package com.edgefromzero.forum.report.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.forum.report.application.ModerationQueueDetail.ReportView;
import com.edgefromzero.forum.report.application.ModerationQueueDetail.ReportedTarget;
import com.edgefromzero.forum.report.application.ModerationQueueDetail.TargetState;
import com.edgefromzero.forum.report.domain.ReportTargetType;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-12: the Moderation queue for holders of {@code MODERATION_QUEUE}: targets with open Reports, oldest first, and one
 * target with its content and open Reports. FRM-14 adds the Threads and Replies that wait for approval
 * ({@code kind PENDING_APPROVAL}), by their creation. Who reported and what they wrote need {@code REPORT_READ}. Authors and
 * reporters come from one batched {@link MemberDirectory} call per page.
 */
@Service
public class ModerationQueue {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    private final ReportStore reports;
    private final MemberDirectory members;

    public ModerationQueue(ReportStore reports, MemberDirectory members) {
        this.reports = reports;
        this.members = members;
    }

    /**
     * One page, filtered and sorted by {@code filter} (ADM-04). {@code page} &lt; 0, {@code size} outside 1–100 or a
     * filter {@link QueueFilter#check} refuses is a {@code 400 VALIDATION_FAILED}.
     */
    @PreAuthorize("hasAuthority('MODERATION_QUEUE')")
    @Transactional(readOnly = true)
    public ModerationQueuePage listModerationQueue(QueueFilter filter, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException(
                    CommonErrorCode.VALIDATION_FAILED, "page must be 0 or more and size 1 to " + MAX_SIZE + ".");
        }
        filter.check();
        var entries = reports.queue(filter, page, size);
        var people = new ArrayList<UUID>();
        for (var entry : entries) {
            people.add(entry.targetType() == ReportTargetType.MEMBER ? entry.targetId() : entry.authorId());
        }
        var found = Members.find(members, people);
        var items = entries.stream().map(entry -> item(entry, found)).toList();
        return new ModerationQueuePage(items, page, size, reports.countQueue(filter));
    }

    /**
     * The target's content and open Reports; {@code 404 NOT_FOUND} when it has none open and does not wait for approval
     * (FRM-14: a pending post is an item of kind {@code PENDING_APPROVAL} without Reports). {@code canReadReports} (the
     * caller holds {@code REPORT_READ}) adds the reporters and their texts.
     */
    @PreAuthorize("hasAuthority('MODERATION_QUEUE')")
    @Transactional(readOnly = true)
    public ModerationQueueDetail getModerationQueueItem(
            ReportTargetType targetType, UUID targetId, boolean canReadReports) {
        var open = reports.openReports(targetType, targetId);
        var content = targetType == ReportTargetType.MEMBER
                ? null
                : reports.content(targetType, targetId).orElse(null);
        var pending = open.isEmpty()
                && content != null
                && !content.deleted()
                && TargetState.PENDING_APPROVAL.name().equals(content.status());
        if (open.isEmpty() && !pending) {
            throw new BusinessException(CommonErrorCode.NOT_FOUND, "This target has no open reports.");
        }
        var authorId = targetType == ReportTargetType.MEMBER ? targetId : content == null ? null : content.authorId();
        var people = new ArrayList<UUID>();
        people.add(authorId);
        if (canReadReports) {
            open.forEach(report -> people.add(report.reporterId()));
        }
        var found = Members.find(members, people);
        var views = open.stream()
                .map(report -> new ReportView(
                        report.id(),
                        report.reason(),
                        canReadReports ? report.text() : null,
                        canReadReports ? report.reporterId() : null,
                        canReadReports ? handle(found.get(report.reporterId())) : null,
                        report.createdAt(),
                        report.hidTarget()))
                .toList();
        return new ModerationQueueDetail(
                pending ? QueueItemKind.PENDING_APPROVAL : QueueItemKind.REPORT,
                targetType,
                targetId,
                target(targetType, content, authorId, found),
                views);
    }

    private static ModerationQueueItem item(ReportStore.QueueEntry entry, Map<UUID, MemberDirectory.Member> found) {
        var member = entry.targetType() == ReportTargetType.MEMBER
                ? found.get(entry.targetId())
                : entry.authorId() == null ? null : found.get(entry.authorId());
        var snippet = entry.targetType() == ReportTargetType.MEMBER
                ? (member == null ? "" : member.displayName())
                : (entry.snippet() == null ? "" : entry.snippet());
        return new ModerationQueueItem(
                entry.kind(),
                entry.targetType(),
                entry.targetId(),
                snippet,
                handle(member),
                entry.reportCount(),
                entry.reasons(),
                entry.hidden(),
                entry.firstReportedAt());
    }

    private static ReportedTarget target(
            ReportTargetType targetType,
            @Nullable ReportStore.ReportedContent content,
            @Nullable UUID authorId,
            Map<UUID, MemberDirectory.Member> found) {
        var author = authorId == null ? null : found.get(authorId);
        var authorHandle = handle(author);
        var authorName = author == null ? null : author.displayName();
        var mutedUntil = author == null ? null : author.mutedUntil();
        if (targetType == ReportTargetType.MEMBER) {
            return new ReportedTarget(
                    author == null ? TargetState.GONE : TargetState.VISIBLE,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    author == null ? null : authorId,
                    authorHandle,
                    authorName,
                    mutedUntil);
        }
        if (content == null) {
            return new ReportedTarget(TargetState.GONE, null, null, null, null, null, null, null, null, null, null);
        }
        var state = content.deleted() ? TargetState.DELETED : TargetState.valueOf(content.status());
        return new ReportedTarget(
                state,
                content.threadNumber(),
                content.threadSlug(),
                content.replyNumber(),
                content.title(),
                content.deleted() ? null : content.bodyHtml(),
                content.createdAt(),
                content.authorId(),
                authorHandle,
                authorName,
                mutedUntil);
    }

    @Nullable
    private static String handle(@Nullable MemberDirectory.Member member) {
        return member == null ? null : member.handle();
    }
}
