package com.edgefromzero.notification.digest.application;

import com.edgefromzero.content.facade.PostDirectory;
import com.edgefromzero.content.facade.PostDirectory.PublishedInPeriod;
import com.edgefromzero.identity.facade.MemberContacts;
import com.edgefromzero.identity.facade.MemberContacts.Contact;
import com.edgefromzero.identity.facade.MemberDirectory;
import com.edgefromzero.notification.digest.domain.DigestFrequency;
import com.edgefromzero.notification.digest.domain.DigestItem;
import com.edgefromzero.notification.digest.domain.DigestItems;
import com.edgefromzero.notification.digest.domain.DigestPeriod;
import com.edgefromzero.notification.email.application.EmailDeliveryService;
import com.edgefromzero.notification.email.domain.DeliveryScope;
import com.edgefromzero.notification.email.domain.EmailPriority;
import com.edgefromzero.notification.email.domain.SeedTemplates;
import com.edgefromzero.notification.inapp.application.NotificationStore;
import com.edgefromzero.notification.inapp.domain.NotificationType;
import com.edgefromzero.notification.preference.application.ChannelDecision;
import com.edgefromzero.notification.preference.domain.Channel;
import com.edgefromzero.notification.preference.domain.PreferenceType;
import java.time.Clock;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * One run of the job {@code notification.digests} (NTF-05). The candidates are read in batches of {@link #BATCH}: the
 * daily run pages over the {@code DAILY} rows, the weekly run over every live, verified Member without one
 * ({@code MemberContacts.verifiedMembers}). The new Posts are read once per run. Each Member gets their digest in a short
 * transaction of their own: their unread rows of the types on {@code DIGEST}, the new Posts when {@code NEW_POST} is on
 * {@code DIGEST}; with neither, nothing. The {@code digest_runs} row and the delivery are written together, so a rerun
 * sends nothing twice; the email sender sends the delivery later, within the daily cap and after the account and
 * notification emails.
 */
@Component
public class Digests {

    static final int BATCH = 200;
    static final String TEMPLATE = SeedTemplates.NOTIFY_DIGEST;

    private static final Logger LOG = LoggerFactory.getLogger(Digests.class);

    private final DigestStore store;
    private final MemberContacts contacts;
    private final MemberDirectory members;
    private final PostDirectory posts;
    private final NotificationStore notifications;
    private final ChannelDecision channels;
    private final EmailDeliveryService emails;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final String siteUrl;

    Digests(
            DigestStore store,
            MemberContacts contacts,
            MemberDirectory members,
            PostDirectory posts,
            NotificationStore notifications,
            ChannelDecision channels,
            EmailDeliveryService emails,
            PlatformTransactionManager transactionManager,
            Clock clock,
            @Value("${platform.public-url}") String publicUrl) {
        this.store = store;
        this.contacts = contacts;
        this.members = members;
        this.posts = posts;
        this.notifications = notifications;
        this.channels = channels;
        this.emails = emails;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.siteUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    /** Runs the digest of {@code frequency} for every candidate; returns how many digests were queued. */
    public int run(DigestFrequency frequency) {
        var period = DigestPeriod.endingAt(frequency, clock.instant());
        var newPosts = posts.findPublishedBetween(period.from(), period.to(), DigestItems.MAX_POSTS);
        var queued = 0;
        UUID cursor = null;
        while (true) {
            List<Contact> batch;
            int read;
            if (frequency == DigestFrequency.DAILY) {
                var ids = store.dailyAfter(cursor, BATCH);
                if (ids.isEmpty()) {
                    break;
                }
                read = ids.size();
                cursor = ids.get(ids.size() - 1);
                var addresses = contacts.emailsOf(new HashSet<>(ids));
                batch = ids.stream()
                        .filter(addresses::containsKey)
                        .map(id -> new Contact(id, addresses.get(id)))
                        .toList();
            } else {
                var verified = contacts.verifiedMembers(cursor, BATCH);
                if (verified.isEmpty()) {
                    break;
                }
                read = verified.size();
                cursor = verified.get(verified.size() - 1).id();
                var daily = store.dailyAmong(verified.stream().map(Contact::id).toList());
                batch = verified.stream()
                        .filter(contact -> !daily.contains(contact.id()))
                        .toList();
            }
            queued += digestBatch(period, newPosts, batch);
            if (read < BATCH) {
                break;
            }
        }
        return queued;
    }

    /**
     * The digests of one batch of candidates that have an address; returns how many were queued. A Member whose
     * digest fails is logged by id and skipped; the next run's period no longer holds the same rows only if it is a day
     * or a week later, so a failure here is rare and costs one digest.
     */
    int digestBatch(DigestPeriod period, PublishedInPeriod newPosts, List<Contact> batch) {
        if (batch.isEmpty()) {
            return 0;
        }
        var names = members.find(batch.stream().map(Contact::id).collect(Collectors.toSet()));
        var queued = 0;
        for (var contact : batch) {
            var member = names.get(contact.id());
            if (member == null) {
                continue;
            }
            try {
                var sent = transactions.execute(status -> digestOne(period, newPosts, contact, member.displayName()));
                if (Boolean.TRUE.equals(sent)) {
                    queued++;
                }
            } catch (RuntimeException e) {
                // Id and class name only: the message may hold the address.
                LOG.warn(
                        "Digest of member {} failed: {}",
                        contact.id(),
                        e.getClass().getName());
            }
        }
        return queued;
    }

    private boolean digestOne(DigestPeriod period, PublishedInPeriod newPosts, Contact contact, String displayName) {
        var chosen = channels.channelsOfMember(contact.id());
        var types = EnumSet.noneOf(NotificationType.class);
        for (var type : NotificationType.values()) {
            if (chosen.get(PreferenceType.of(type)) == Channel.DIGEST) {
                types.add(type);
            }
        }
        var lines = notifications
                .unreadBetween(contact.id(), types, period.from(), period.to(), DigestItems.MAX_NOTIFICATIONS + 1)
                .stream()
                .map(line -> new DigestItem(line.title(), line.link()))
                .toList();
        var withPosts = chosen.get(PreferenceType.NEW_POST) == Channel.DIGEST && newPosts.total() > 0;
        if (lines.isEmpty() && !withPosts) {
            return false;
        }
        if (!store.insertRun(contact.id(), period.frequency(), period.start(), clock.instant())) {
            return false;
        }
        var postItems = withPosts
                ? newPosts.newest().stream()
                        .map(post -> new DigestItem(post.title(), "/posts/" + post.slug() + "/"))
                        .toList()
                : List.<DigestItem>of();
        var items = new ArrayList<Map<String, Object>>();
        for (var item : DigestItems.of(siteUrl, lines, postItems, withPosts ? newPosts.total() : 0)) {
            items.add(Map.of("title", item.title(), "link", item.link()));
        }
        emails.enqueue(
                contact.email(),
                contact.id(),
                TEMPLATE,
                Map.of("displayName", displayName, "periodLabel", period.label(), "items", items),
                EmailPriority.DIGEST,
                DeliveryScope.digest());
        return true;
    }
}
