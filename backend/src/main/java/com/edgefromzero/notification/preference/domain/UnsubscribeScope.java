package com.edgefromzero.notification.preference.domain;

import java.util.UUID;

/**
 * What one unsubscribe token can turn off (ADR 0030): a Member and a notification type (or {@link #DIGEST}), or a
 * newsletter subscriber. Exactly one of the two forms is set.
 */
public record UnsubscribeScope(UUID userId, String type, UUID subscriberId) {

    public static final String DIGEST = "DIGEST";
    public static final String NEWSLETTER = "NEWSLETTER";

    public UnsubscribeScope {
        var member = userId != null && type != null && !type.isBlank() && subscriberId == null;
        var subscriber = userId == null && type == null && subscriberId != null;
        if (!member && !subscriber) {
            throw new IllegalArgumentException("An unsubscribe scope is a Member and a type, or a subscriber");
        }
        if (NEWSLETTER.equals(type)) {
            throw new IllegalArgumentException("A newsletter scope names the subscriber, not a Member");
        }
    }

    public static UnsubscribeScope ofMember(UUID userId, String type) {
        return new UnsubscribeScope(userId, type, null);
    }

    public static UnsubscribeScope ofSubscriber(UUID subscriberId) {
        return new UnsubscribeScope(null, null, subscriberId);
    }

    /** The scope a delivery names: its subscriber for {@code NEWSLETTER}, otherwise its Member and type. */
    public static UnsubscribeScope ofDelivery(UUID userId, String unsubscribeType, UUID subscriberId) {
        return NEWSLETTER.equals(unsubscribeType) ? ofSubscriber(subscriberId) : ofMember(userId, unsubscribeType);
    }

    public boolean isSubscriber() {
        return subscriberId != null;
    }

    public boolean isDigest() {
        return DIGEST.equals(type);
    }
}
