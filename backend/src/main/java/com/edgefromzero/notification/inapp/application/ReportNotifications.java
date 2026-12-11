package com.edgefromzero.notification.inapp.application;

import com.edgefromzero.forum.facade.ReportTargets;
import com.edgefromzero.identity.facade.MemberDirectory;
import com.edgefromzero.notification.inapp.domain.NotificationType;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-12 slice B2: the notifications about Reports (ADR 0031: notification names the staff through
 * {@link MemberDirectory#staffWith}; the forum names the reporters). A new Report tells every Moderator and Administrator
 * ({@code MODERATION_QUEUE}, link {@code /admin/moderation?target=<type>:<id>}), except those who still have an unread
 * row with that link, unless this Report hid the target (flood control). A decision tells each reporter the outcome
 * ({@code REPORT_OUTCOME}) and, with a Ban request, the Administrators ({@code MODERATION_QUEUE}). Titles name the
 * Thread through {@link ReportTargets} or the Member's handle, never a Report's text. Runs in the subscriber's transaction
 * with its inbox row, and {@link Notifications#notify} is unique per source event and type, so a second delivery writes
 * nothing more.
 */
@Service
public class ReportNotifications {

    static final String MODERATOR = "MODERATOR";
    static final String ADMIN = "ADMIN";
    static final String MEMBER = "MEMBER";
    static final String REPLY = "REPLY";

    private final ReportTargets targets;
    private final MemberDirectory members;
    private final NotificationStore store;
    private final Notifications notifications;

    public ReportNotifications(
            ReportTargets targets, MemberDirectory members, NotificationStore store, Notifications notifications) {
        this.targets = targets;
        this.members = members;
        this.store = store;
        this.notifications = notifications;
    }

    /**
     * Title "New report about &lt;what&gt;", or "Hidden by reports, waiting for review: &lt;what&gt;" when this Report hid
     * the target.
     *
     * @return how many Notifications were written
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int reportCreated(UUID eventId, String targetType, UUID targetId, boolean hidden) {
        var staff = new HashSet<UUID>(members.staffWith(MODERATOR));
        staff.addAll(members.staffWith(ADMIN));
        var link = "/admin/moderation?target=" + targetType + ":" + targetId;
        if (!hidden && !staff.isEmpty()) {
            staff.removeAll(store.withUnreadLink(staff, NotificationType.MODERATION_QUEUE, link));
        }
        if (staff.isEmpty()) {
            return 0;
        }
        var subject = subject(targetType, targetId);
        var title = hidden
                ? "Hidden by reports, waiting for review: " + subject.label()
                : "New report about " + subject.label();
        return notifications.notify(staff, NotificationType.MODERATION_QUEUE, title, link, eventId);
    }

    /**
     * Each reporter: "Your report about &lt;what&gt; was reviewed: &lt;outcome&gt;", linking to the Thread while it is
     * visible, to the Member's page for a Member, else to {@code /forum}. With {@code banRequested}, the Administrators:
     * "Ban requested for @&lt;handle&gt;", linking to the account's admin page.
     *
     * @return how many Notifications were written
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int reportDecided(
            UUID eventId,
            String targetType,
            UUID targetId,
            String decision,
            boolean banRequested,
            @Nullable Collection<UUID> reporterIds) {
        var subject = subject(targetType, targetId);
        var written = 0;
        if (reporterIds != null && !reporterIds.isEmpty()) {
            var title = "Your report about " + subject.label() + " was reviewed: " + outcome(decision);
            written += notifications.notify(
                    Set.copyOf(reporterIds), NotificationType.REPORT_OUTCOME, title, subject.link(), eventId);
        }
        if (banRequested && subject.authorId() != null) {
            var admins = members.staffWith(ADMIN);
            var author = members.find(Set.of(subject.authorId())).get(subject.authorId());
            var who = author == null ? "a deleted account" : "@" + author.handle();
            written += notifications.notify(
                    admins,
                    NotificationType.MODERATION_QUEUE,
                    "Ban requested for " + who,
                    "/admin/users/" + subject.authorId(),
                    eventId);
        }
        return written;
    }

    /** What the Report is about: a label for titles, the reporter's link and the author (null for a system Thread). */
    private Subject subject(String targetType, UUID targetId) {
        if (MEMBER.equals(targetType)) {
            var member = members.find(Set.of(targetId)).get(targetId);
            return member == null
                    ? new Subject("a member", "/forum", targetId)
                    : new Subject("@" + member.handle(), "/members/" + member.handle(), targetId);
        }
        return targets.threadOf(targetType, targetId)
                .map(thread -> {
                    var label = REPLY.equals(targetType) ? "a reply in " + thread.title() : thread.title();
                    var link = !thread.visible()
                            ? "/forum"
                            : "/forum/t/" + thread.number() + "/" + thread.slug()
                                    + (thread.replyNumber() == null ? "" : "#reply-" + thread.replyNumber());
                    return new Subject(label, link, thread.authorId());
                })
                .orElse(new Subject("a forum post", "/forum", null));
    }

    private static String outcome(String decision) {
        return switch (decision) {
            case "HIDDEN" -> "content hidden";
            case "DELETED" -> "content removed";
            case "AUTHOR_MUTED" -> "action taken against the author";
            default -> "no action";
        };
    }

    private record Subject(
            String label, String link, @Nullable UUID authorId) {}
}
