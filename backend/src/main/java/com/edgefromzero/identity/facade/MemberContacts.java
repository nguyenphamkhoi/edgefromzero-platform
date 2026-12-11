package com.edgefromzero.identity.facade;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The email addresses notification needs to email a Member (ADR 0031, Phase 2 plan decision 42): for notification
 * emails only, read when the delivery row is written, in the caller's transaction. Never logged. NTF-05 adds
 * {@code verifiedMembers(afterId, limit)}.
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
}
