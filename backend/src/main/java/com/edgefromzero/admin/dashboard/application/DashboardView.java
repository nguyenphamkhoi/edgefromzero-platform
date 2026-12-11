package com.edgefromzero.admin.dashboard.application;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import org.springframework.lang.Nullable;

/**
 * The dashboard (ADM-03): counts and status lines only. {@code email}, {@code deadLetters}, {@code backup} and
 * {@code restoreTest} are null without {@code EMAIL_HEALTH}; {@code forum.openReports} is null without
 * {@code MODERATION_QUEUE} (and until FRM-12 builds the Reports).
 */
public record DashboardView(
        Instant generatedAt,
        DashboardMembers members,
        DashboardPosts posts,
        DashboardForum forum,
        @Nullable DashboardEmail email,
        @Nullable List<DashboardDeadLetterCount> deadLetters,
        @Nullable DashboardJobStatus backup,
        @Nullable DashboardJobStatus restoreTest) {

    public record DashboardMembers(long total, long newThisWeek) {}

    public record DashboardPosts(long published, long inReview, long scheduled, long viewsLast7Days) {}

    public record DashboardForum(
            long threadsLast7Days,
            long repliesLast7Days,
            @Nullable Long openReports) {}

    public record DashboardEmail(long sentToday, int dailyLimit, long failed) {}

    public record DashboardDeadLetterCount(String module, long count) {}

    /** The last backup or restore test; {@code at} and {@code detail} are null when the status is unknown. */
    public record DashboardJobStatus(
            @Schema(allowableValues = {"ok", "failed", "unknown"})
            String status,

            @Nullable Instant at,
            @Nullable String detail) {}
}
