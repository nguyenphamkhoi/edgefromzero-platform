package com.edgefromzero.notification.inapp.application;

import com.edgefromzero.forum.facade.ThreadDirectory;
import com.edgefromzero.identity.facade.MemberDirectory;
import com.edgefromzero.notification.inapp.domain.NotificationType;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-10 slice B: a new Reply in a watched Thread reaches the watchers the forum named ({@code recipientIds} of
 * {@code forum.reply.created}, ADR 0031) as {@code REPLY_IN_WATCHED}, through their channel (NTF-04). One
 * {@link ThreadDirectory} and one {@link MemberDirectory} call; nothing when no one is named or the Thread is no longer
 * visible. Runs in the subscriber's transaction with its inbox row, and {@link Notifications#notify} is unique per
 * source event, so a second delivery writes nothing more.
 */
@Service
public class WatchedReplyNotifications {

    /** The author shown when the account is gone or unknown to the directory. */
    static final String UNKNOWN_AUTHOR = "Someone";

    private final ThreadDirectory threads;
    private final MemberDirectory members;
    private final Notifications notifications;

    public WatchedReplyNotifications(ThreadDirectory threads, MemberDirectory members, Notifications notifications) {
        this.threads = threads;
        this.members = members;
        this.notifications = notifications;
    }

    /**
     * Title "&lt;author display name&gt; replied in &lt;thread title&gt;", link {@code /forum/t/<n>/<slug>#reply-<number>}.
     *
     * @return how many Notifications were written
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int replyCreated(
            UUID eventId, UUID threadId, int replyNumber, UUID authorId, Collection<UUID> recipientIds) {
        if (recipientIds == null || recipientIds.isEmpty()) {
            return 0;
        }
        var thread = threads.byId(threadId);
        if (thread.isEmpty()) {
            return 0;
        }
        var summary = thread.get();
        var author = authorId == null ? null : members.find(Set.of(authorId)).get(authorId);
        var name = author == null ? UNKNOWN_AUTHOR : author.displayName();
        var title = name + " replied in " + summary.title();
        var link = "/forum/t/" + summary.number() + "/" + summary.slug() + "#reply-" + replyNumber;
        return notifications.notify(Set.copyOf(recipientIds), NotificationType.REPLY_IN_WATCHED, title, link, eventId);
    }
}
