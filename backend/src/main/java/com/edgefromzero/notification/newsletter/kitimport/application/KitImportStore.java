package com.edgefromzero.notification.newsletter.kitimport.application;

import com.edgefromzero.notification.newsletter.domain.SubscriberStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * SQL of the Kit import (MIG-04) on {@code notification.newsletter_subscribers}; every method runs in the caller's
 * transaction and works in batches of at most {@link #BATCH} addresses per statement. Addresses are passed normalised
 * and are never logged.
 */
public interface KitImportStore {

    int BATCH = 1000;

    /** The state of every address among {@code emails} that already has a row, by address. */
    Map<String, SubscriberStatus> statusesOf(Collection<String> emails);

    /**
     * Upserts the rows on {@code lower(email)}: a new address is inserted ({@code source} {@code kit}), a
     * {@code PENDING} row takes the row's state, dates and an empty confirm token, any other row is left as it is.
     */
    Written upsert(List<KitRow> rows, String actor, Instant now);

    /** One address to write; {@code id} is used only when the address is new. */
    record KitRow(
            UUID id,
            String email,
            SubscriberStatus status,
            @Nullable Instant confirmedAt,
            @Nullable Instant unsubscribedAt) {

        @Override
        public String toString() {
            return "KitRow[status=" + status + "]";
        }
    }

    /** What an upsert changed; the rows it left alone are the rest. */
    record Written(int confirmedCreated, int unsubscribedCreated, int pendingUpgraded) {}
}
