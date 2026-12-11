package com.edgefromzero.identity.facade;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The email addresses notification needs to email a Member (ADR 0031, Phase 2 plan decision 42): for notification
 * emails only, read when the delivery row is written, in the caller's transaction. Never logged. NTF-05 adds
 * {@link #verifiedMembers}, the paging read of the weekly digest's candidates.
 */
public interface MemberContacts {

    /** The most ids one call takes. */
    int MAX_IDS = 500;

    /**
     * The addresses of the accounts among {@code ids} that are {@code ACTIVE}, have a verified email and no active Ban;
     * every other id (unknown, unverified, scheduled for deletion, deleted, banned) is absent from the map. More than
     * {@link #MAX_IDS} ids is a programming error ({@link IllegalArgumentException}).
     */
    Map<UUID, String> emailsOf(Set<UUID> ids);

    /**
     * NTF-05: the accounts {@link #emailsOf} would answer (live, verified, not banned) with an id after {@code afterId}
     * ({@code null}: from the start), in id order, at most {@code limit}. A {@code limit} outside 1 to {@link #MAX_IDS}
     * is a programming error ({@link IllegalArgumentException}).
     */
    List<Contact> verifiedMembers(UUID afterId, int limit);

    /** One Member and the address to email them at; the address stays out of {@code toString()}. */
    record Contact(UUID id, String email) {

        @Override
        public String toString() {
            return "Contact[id=" + id + "]";
        }
    }
}
