package com.edgefromzero.notification.email.infrastructure;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.EventSubscriber;
import com.edgefromzero.notification.email.application.EmailDeliveryService;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Stops a banned member's emails (NTF-04, Phase 2 plan decision 34): on {@code identity.user.banned} the member's
 * {@code PENDING} deliveries of every priority but {@code ACCOUNT} become {@code DISCARDED}, in one transaction with
 * the inbox row, so a second delivery of the event changes nothing. New notification emails stop by themselves:
 * {@code MemberContacts} gives no address for a banned account.
 */
@Component
public class BanMailStopSubscriber {

    /** The consumer's own view of {@code identity.user.banned}; {@code until} is not needed here. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Banned(UUID userId) {}

    private final EmailDeliveryService emails;
    private final ObjectMapper objectMapper;

    BanMailStopSubscriber(EmailDeliveryService emails, ObjectMapper objectMapper) {
        this.emails = emails;
        this.objectMapper = objectMapper;
    }

    @EventSubscriber(name = "notification.ban-mail-stop", patterns = "identity.user.banned", schema = "notification")
    public void onBanned(EventEnvelope event) {
        emails.discardPendingOf(read(event).userId());
    }

    private Banned read(EventEnvelope event) {
        try {
            var banned = objectMapper.treeToValue(event.payload(), Banned.class);
            if (banned == null || banned.userId() == null) {
                throw new IllegalArgumentException("Event " + event.eventId() + " names no member");
            }
            return banned;
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Unreadable payload of event " + event.eventId());
        }
    }
}
