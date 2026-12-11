package com.edgefromzero.notification.inapp.application;

import com.edgefromzero.forum.facade.ThreadDirectory;
import com.edgefromzero.identity.facade.MemberDirectory;
import com.edgefromzero.notification.inapp.domain.NotificationType;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-05 slice B2 (hand-over from NTF-04): the Members a forum post mentions ({@code mentionedUserIds} of
 * {@code forum.member.mentioned}, ADR 0031) get {@code MENTION} through their channel (email by default). One
 * {@link ThreadDirectory} and one {@link MemberDirectory} call; nothing when no one is named or the Thread is no longer
 * visible. Runs in the subscriber's transaction with its inbox row, and {@link Notifications#notify} is unique per
 * source event, so a second delivery writes nothing more.
 */
@Service
public class MentionNotifications {

    /** The author shown when the account is gone or unknown to the directory. */
    static final String UNKNOWN_AUTHOR = "Someone";

    private final ThreadDirectory threads;
    private final MemberDirectory members;
    private final Notifications notifications;

    public MentionNotifications(ThreadDirectory threads, MemberDirectory members, Notifications notifications) {
        this.threads = threads;
        this.members = members;
        this.notifications = notifications;
    }

    /**
     * Title "&lt;author display name&gt; mentioned you in &lt;thread title&gt;", link {@code /forum/t/<n>/<slug>}, with
     * {@code #reply-<number>} for a Reply.
     *
     * @param replyNumber null for a Thread's first post
     * @return how many Notifications were written
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int mentioned(
            UUID eventId,
            UUID threadId,
            @Nullable Integer replyNumber,
            @Nullable UUID authorId,
            Collection<UUID> mentionedUserIds) {
        if (mentionedUserIds == null || mentionedUserIds.isEmpty()) {
            return 0;
        }
        var thread = threads.byId(threadId);
        if (thread.isEmpty()) {
            return 0;
        }
        var summary = thread.get();
        var author = authorId == null ? null : members.find(Set.of(authorId)).get(authorId);
        var name = author == null ? UNKNOWN_AUTHOR : author.displayName();
        var title = name + " mentioned you in " + summary.title();
        var link = "/forum/t/" + summary.number() + "/" + summary.slug()
                + (replyNumber == null ? "" : "#reply-" + replyNumber);
        var recipients = authorId == null ? Set.copyOf(mentionedUserIds) : withoutAuthor(mentionedUserIds, authorId);
        if (recipients.isEmpty()) {
            return 0;
        }
        return notifications.notify(recipients, NotificationType.MENTION, title, link, eventId);
    }

    /** The forum never names the author; a payload that does is not trusted to notify them. */
    private static Set<UUID> withoutAuthor(Collection<UUID> ids, UUID authorId) {
        return ids.stream().filter(id -> !id.equals(authorId)).collect(Collectors.toUnmodifiableSet());
    }
}
