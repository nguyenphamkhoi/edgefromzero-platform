package com.edgefromzero.admin.dashboard.application;

import com.edgefromzero.admin.dashboard.domain.StatusLine;
import com.edgefromzero.common.event.DeadLetters;
import com.edgefromzero.content.facade.PostStats;
import com.edgefromzero.forum.facade.ForumStats;
import com.edgefromzero.identity.facade.MemberStats;
import com.edgefromzero.notification.facade.EmailStats;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ADM-03: staff ({@code DASHBOARD_VIEW}, {@code mfa: true}) read the dashboard, composed from the read-only statistics
 * facades of the modules and {@link DeadLetters}; this module reads no other schema. A section beyond the basics needs
 * the permission of the page it links to (least privilege, spec section 3).
 */
@Service
public class ReadDashboard {

    /** UTC days counted by {@code viewsLast7Days}, today included. */
    static final int VIEW_DAYS = 7;

    private final MemberStats members;
    private final PostStats posts;
    private final ForumStats forum;
    private final EmailStats email;
    private final DeadLetters deadLetters;
    private final StatusFiles statusFiles;
    private final Clock clock;

    public ReadDashboard(
            MemberStats members,
            PostStats posts,
            ForumStats forum,
            EmailStats email,
            DeadLetters deadLetters,
            StatusFiles statusFiles,
            Clock clock) {
        this.members = members;
        this.posts = posts;
        this.forum = forum;
        this.email = email;
        this.deadLetters = deadLetters;
        this.statusFiles = statusFiles;
        this.clock = clock;
    }

    /**
     * {@code emailHealth}: the caller holds {@code EMAIL_HEALTH}, so the email, Dead letter and backup sections show;
     * {@code moderationQueue}: the caller holds {@code MODERATION_QUEUE}, so the open Reports show.
     */
    @PreAuthorize("hasAuthority('DASHBOARD_VIEW')")
    @Transactional(readOnly = true)
    public DashboardView readDashboard(boolean emailHealth, boolean moderationQueue) {
        var now = clock.instant();
        var today = LocalDate.ofInstant(now, ZoneOffset.UTC);
        var memberCounts = members.counts();
        var postCounts = posts.counts();
        var forumCounts = forum.lastSevenDays();
        var memberView = new DashboardView.DashboardMembers(memberCounts.total(), memberCounts.newThisWeek());
        var postView = new DashboardView.DashboardPosts(
                postCounts.published(),
                postCounts.inReview(),
                postCounts.scheduled(),
                posts.views(today.minusDays(VIEW_DAYS - 1), today));
        Long openReports = moderationQueue ? forum.openReports() : null;
        var forumView = new DashboardView.DashboardForum(forumCounts.threads(), forumCounts.replies(), openReports);
        if (!emailHealth) {
            return new DashboardView(now, memberView, postView, forumView, null, null, null, null);
        }
        var emailCounts = email.counts();
        var deadLetterCounts = deadLetters.countByModule(DeadLetters.Status.DEAD).entrySet().stream()
                .map(e -> new DashboardView.DashboardDeadLetterCount(e.getKey(), e.getValue()))
                .toList();
        return new DashboardView(
                now,
                memberView,
                postView,
                forumView,
                new DashboardView.DashboardEmail(
                        emailCounts.sentToday(), emailCounts.dailyLimit(), emailCounts.failed()),
                deadLetterCounts,
                job(statusFiles.backup()),
                job(statusFiles.restoreTest()));
    }

    private static DashboardView.DashboardJobStatus job(StatusLine line) {
        return new DashboardView.DashboardJobStatus(line.status(), line.at(), line.detail());
    }
}
