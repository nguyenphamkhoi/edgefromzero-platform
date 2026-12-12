package com.edgefromzero.journal.facade;

import java.util.Optional;
import java.util.UUID;

/**
 * The stored post of a Shared trade (JRN-15, ARCHITECTURE 6.1, ADR 0024 and 0032): the one facade method that returns
 * journal data, and it returns only the anonymised projection the owner previewed and posted. Read by the forum's
 * subscriber {@code forum.shared-trade}; never the Trade behind it.
 */
public interface SharedTradeView {

    /** The Shared trade {@code shareId}; empty when it does not exist (also after the owner's account deletion). */
    Optional<SharedTrade> find(UUID shareId);

    /**
     * The stored projection of a Shared trade.
     *
     * @param title the Thread's title, 10–120 characters
     * @param bodyHtml the first post, already sanitized by the forum policy, with its public image elements
     * @param status {@code SHARED} or {@code UNSHARED}
     */
    record SharedTrade(UUID shareId, UUID ownerId, String title, String bodyHtml, String status) {

        public static final String SHARED = "SHARED";

        public boolean shared() {
            return SHARED.equals(status);
        }
    }
}
