package com.edgefromzero.notification.inapp.application;

import com.edgefromzero.notification.inapp.domain.NotificationLink;
import com.edgefromzero.notification.inapp.domain.NotificationTitle;
import com.edgefromzero.notification.inapp.domain.NotificationType;
import java.time.Clock;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The one way into a Member's bell (NTF-01): the notification module's subscribers of other modules' events call
 * {@link #notify} with the recipients the event names (ADR 0031). NTF-04 adds the channel decision (in-app, email,
 * digest, off) inside {@code notify} and keeps its signature; until then every recipient gets a row.
 */
@Service
public class Notifications {

    private final NotificationStore store;
    private final Clock clock;

    public Notifications(NotificationStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    /**
     * Writes one row per recipient in the caller's transaction (the subscriber's, with its inbox row), unique per
     * recipient, source event and type: delivering the same event twice writes nothing more. {@code title} is plain text,
     * cut to 200 characters with an ellipsis; {@code link} is a site-relative path. A blank title, a link that is not a
     * site-relative path, a missing type or source event is a programming error ({@link IllegalArgumentException}).
     *
     * @return how many rows were written
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int notify(Set<UUID> recipients, NotificationType type, String title, String link, UUID sourceEventId) {
        if (type == null || sourceEventId == null) {
            throw new IllegalArgumentException("A notification needs a type and a source event");
        }
        var checkedTitle = NotificationTitle.of(title);
        var checkedLink = NotificationLink.of(link);
        if (recipients == null || recipients.isEmpty()) {
            return 0;
        }
        if (recipients.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("A recipient id is missing");
        }
        return store.insertAll(Set.copyOf(recipients), type, checkedTitle, checkedLink, sourceEventId, clock.instant());
    }
}
