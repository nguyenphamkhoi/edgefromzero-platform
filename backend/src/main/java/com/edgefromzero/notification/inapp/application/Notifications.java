package com.edgefromzero.notification.inapp.application;

import com.edgefromzero.identity.facade.MemberContacts;
import com.edgefromzero.notification.email.application.EmailDeliveryService;
import com.edgefromzero.notification.email.domain.DeliveryScope;
import com.edgefromzero.notification.email.domain.EmailPriority;
import com.edgefromzero.notification.inapp.domain.NotificationLink;
import com.edgefromzero.notification.inapp.domain.NotificationTitle;
import com.edgefromzero.notification.inapp.domain.NotificationType;
import com.edgefromzero.notification.preference.application.ChannelDecision;
import com.edgefromzero.notification.preference.domain.Channel;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The one way into a Member's bell (NTF-01): the notification module's subscribers of other modules' events call
 * {@link #notify} with the recipients the event names (ADR 0031). NTF-04 adds the channel decision inside
 * {@code notify} and keeps its signature: by the Member's Preference or its default (Phase 2 plan decision 10),
 * {@code IN_APP} writes the row, {@code EMAIL} the row and an email delivery, {@code DIGEST} the row (the next digest
 * picks it up, NTF-05), {@code OFF} nothing.
 */
@Service
public class Notifications {

    static final String PREFERENCES_PATH = "/account/preferences";

    private final NotificationStore store;
    private final ChannelDecision channels;
    private final MemberContacts contacts;
    private final EmailDeliveryService emails;
    private final Clock clock;
    private final String publicUrl;

    public Notifications(
            NotificationStore store,
            ChannelDecision channels,
            MemberContacts contacts,
            EmailDeliveryService emails,
            Clock clock,
            @Value("${platform.public-url}") String publicUrl) {
        this.store = store;
        this.channels = channels;
        this.contacts = contacts;
        this.emails = emails;
        this.clock = clock;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    /**
     * Writes one row per recipient whose channel is not {@code OFF}, in the caller's transaction (the subscriber's, with
     * its inbox row), unique per recipient, source event and type: delivering the same event twice writes nothing more,
     * and no second email. For the recipients on {@code EMAIL}, the addresses come from one batched
     * {@link MemberContacts#emailsOf} call; a recipient without an address (not verified, not live, banned) gets the row
     * only. {@code title} is plain text, cut to 200 characters with an ellipsis; {@code link} is a site-relative path. A
     * blank title, a link that is not a site-relative path, a missing type or source event is a programming error
     * ({@link IllegalArgumentException}).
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
        var chosen = channels.channelsOf(Set.copyOf(recipients), type);
        var withRow = chosen.entrySet().stream()
                .filter(e -> e.getValue().writesRow())
                .map(Map.Entry::getKey)
                .collect(Collectors.toUnmodifiableSet());
        if (withRow.isEmpty()) {
            return 0;
        }
        var written = store.insertAll(withRow, type, checkedTitle, checkedLink, sourceEventId, clock.instant());
        var byEmail =
                written.stream().filter(id -> chosen.get(id) == Channel.EMAIL).toList();
        if (!byEmail.isEmpty()) {
            enqueueEmails(byEmail, type, checkedTitle, checkedLink);
        }
        return written.size();
    }

    private void enqueueEmails(
            List<UUID> recipients, NotificationType type, NotificationTitle title, NotificationLink link) {
        var addresses = new HashMap<UUID, String>();
        for (var from = 0; from < recipients.size(); from += MemberContacts.MAX_IDS) {
            var chunk = recipients.subList(from, Math.min(from + MemberContacts.MAX_IDS, recipients.size()));
            addresses.putAll(contacts.emailsOf(Set.copyOf(chunk)));
        }
        if (addresses.isEmpty()) {
            return;
        }
        var variables = Map.<String, Object>of(
                "title", title.value(),
                "link", publicUrl + link.value(),
                "preferencesUrl", publicUrl + PREFERENCES_PATH);
        // Sorted, so the deliveries of one notify are written in one order.
        var sorted = new ArrayList<>(addresses.keySet());
        sorted.sort(null);
        for (var member : sorted) {
            emails.enqueue(
                    addresses.get(member),
                    member,
                    "NOTIFY_" + type.name(),
                    variables,
                    EmailPriority.NOTIFICATION,
                    DeliveryScope.of(type));
        }
    }
}
