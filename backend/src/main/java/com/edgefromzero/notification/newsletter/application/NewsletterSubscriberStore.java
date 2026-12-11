package com.edgefromzero.notification.newsletter.application;

import com.edgefromzero.notification.newsletter.domain.SubscriberStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * SQL of {@code notification.newsletter_subscribers} (NTF-06); every method runs in the caller's transaction. Addresses
 * are passed normalised (trimmed, lower-cased); they are never logged.
 */
public interface NewsletterSubscriberStore {

    /** The row of the address, locked for the rest of the transaction. */
    Optional<StoredSubscriber> lockByEmail(String email);

    /** Inserts a {@code PENDING} form row; false when the address already has a row (a parallel request won). */
    boolean insertPending(UUID id, String email, String tokenHash, Instant expiresAt, Instant now);

    /** Sets the row {@code PENDING} with a new token; the earlier token stops working. */
    void renewPending(UUID id, String tokenHash, Instant expiresAt, Instant now);

    /**
     * The Double opt-in: one conditional update of the {@code PENDING} row whose unexpired token has this hash; false
     * when no row matched (unknown, used or expired).
     */
    boolean confirm(String tokenHash, Instant now);

    /**
     * Inserts the Member's address {@code CONFIRMED} ({@code source = member}), or links and confirms the existing row
     * of that address; a row already confirmed and linked to the Member is left as it is.
     */
    void subscribeMember(UUID userId, String email, Instant now);

    /**
     * Sets {@code UNSUBSCRIBED} on the rows linked to the Member and, when given, the row of their verified address;
     * returns how many changed.
     */
    int unsubscribeMember(UUID userId, @Nullable String email, Instant now);

    /** Sets {@code UNSUBSCRIBED} on the subscriber's row (one-click unsubscribe from an issue, NTF-07); false when not changed. */
    boolean unsubscribeById(UUID id, Instant now);

    /** Whether a row linked to the Member or of their verified address (when given) is {@code CONFIRMED}. */
    boolean isConfirmedFor(UUID userId, @Nullable String email);

    /** Confirmed Subscribers with an id greater than {@code afterId} (all when null), in id order, at most {@code limit}. */
    List<ConfirmedSubscriber> confirmedAfter(@Nullable UUID afterId, int limit);

    /** Deletes the rows linked to the Member (the account was deleted); returns how many. */
    int deleteOfUser(UUID userId);

    /** The rows linked to the Member, for the data export, oldest first. */
    List<ExportedSubscription> allOf(UUID userId);

    /** The id and state of a row, for the form request. */
    record StoredSubscriber(UUID id, SubscriberStatus status) {}

    /** One row of the data export. */
    record ExportedSubscription(
            String email,
            SubscriberStatus status,
            String source,
            @Nullable Instant confirmedAt,
            @Nullable Instant unsubscribedAt,
            Instant createdAt) {

        @Override
        public String toString() {
            return "ExportedSubscription[status=" + status + "]";
        }
    }
}
