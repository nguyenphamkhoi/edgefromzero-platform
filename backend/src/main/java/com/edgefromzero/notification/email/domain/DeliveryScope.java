package com.edgefromzero.notification.email.domain;

import com.edgefromzero.notification.inapp.domain.NotificationType;
import java.util.UUID;

/**
 * What the unsubscribe link of a queued email turns off (Phase 2 plan decision 41): one notification type or the
 * digest of the delivery's Member, or one newsletter subscriber. The delivery stores only this scope
 * ({@code unsubscribe_type}, {@code unsubscribe_subscriber_id}); the email sender issues a fresh token for it when it
 * sends the email (ADR 0030 as amended).
 *
 * @param type a {@link NotificationType} name, {@link #DIGEST} or {@link #NEWSLETTER}
 * @param subscriberId the newsletter subscriber, set exactly when {@code type} is {@link #NEWSLETTER}
 */
public record DeliveryScope(String type, UUID subscriberId) {

    public static final String DIGEST = "DIGEST";
    public static final String NEWSLETTER = "NEWSLETTER";

    public DeliveryScope {
        if (type == null || type.isBlank()) {
            throw new IllegalArgumentException("An unsubscribe scope needs a type");
        }
        if (NEWSLETTER.equals(type) != (subscriberId != null)) {
            throw new IllegalArgumentException("A newsletter scope needs its subscriber, any other scope none");
        }
    }

    /** The link turns this notification type off for the delivery's Member. */
    public static DeliveryScope of(NotificationType type) {
        return new DeliveryScope(type.name(), null);
    }

    /** The link turns off every type the delivery's Member receives in the digest (NTF-05). */
    public static DeliveryScope digest() {
        return new DeliveryScope(DIGEST, null);
    }

    /** The link unsubscribes this newsletter subscriber (NTF-07). */
    public static DeliveryScope newsletter(UUID subscriberId) {
        return new DeliveryScope(NEWSLETTER, subscriberId);
    }
}
