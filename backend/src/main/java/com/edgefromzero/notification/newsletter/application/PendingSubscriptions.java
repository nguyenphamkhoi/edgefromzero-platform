package com.edgefromzero.notification.newsletter.application;

import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.notification.newsletter.domain.ConfirmToken;
import com.edgefromzero.notification.newsletter.domain.NewsletterAddress;
import java.time.Instant;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The database part of a form request (NTF-06): a new address is inserted {@code PENDING} with a token, a pending or
 * unsubscribed one gets a new token, and both publish the sensitive event {@value #EVENT_TYPE} in the same transaction;
 * a confirmed address changes nothing. The link (with the raw token in its fragment, ADR 0026) exists only in that
 * event, which is deleted after delivery (Phase 2 plan decision 29).
 */
@Component
public class PendingSubscriptions {

    public static final String EVENT_TYPE = "notification.newsletter.confirmation-requested";
    static final String SCHEMA = "notification";

    /** The payload of {@value #EVENT_TYPE} (v1); it holds an address and a link with a token, so it is sensitive. */
    public record ConfirmationRequested(UUID subscriberId, String email, String link, Instant expiresAt) {

        @Override
        public String toString() {
            return "ConfirmationRequested[subscriberId=" + subscriberId + "]";
        }
    }

    private final NewsletterSubscriberStore store;
    private final OutboxPublisher outbox;
    private final String publicUrl;

    PendingSubscriptions(
            NewsletterSubscriberStore store,
            OutboxPublisher outbox,
            @Value("${platform.public-url:http://localhost:5183}") String publicUrl) {
        this.store = store;
        this.outbox = outbox;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    /** Returns true when a confirmation email was requested (false for a confirmed address). */
    @Transactional
    public boolean request(NewsletterAddress address, Instant now) {
        var email = address.value();
        var token = ConfirmToken.generate();
        var expiresAt = now.plus(ConfirmToken.VALIDITY);
        var existing = store.lockByEmail(email);
        if (existing.isEmpty()) {
            var id = Ids.newId();
            if (store.insertPending(id, email, token.hash(), expiresAt, now)) {
                publish(id, email, token, expiresAt);
                return true;
            }
            existing = store.lockByEmail(email); // a parallel request inserted the address first
        }
        var subscriber = existing.orElseThrow(() -> new IllegalStateException("The subscriber row vanished"));
        if (!subscriber.status().sendsConfirmationOnRequest()) {
            return false;
        }
        store.renewPending(subscriber.id(), token.hash(), expiresAt, now);
        publish(subscriber.id(), email, token, expiresAt);
        return true;
    }

    private void publish(UUID id, String email, ConfirmToken token, Instant expiresAt) {
        var link = publicUrl + "/subscribe/confirm#token=" + token.raw();
        outbox.publishSensitive(SCHEMA, EVENT_TYPE, 1, new ConfirmationRequested(id, email, link, expiresAt));
    }
}
