package com.edgefromzero.identity.trustlevel.application;

import com.edgefromzero.identity.trustlevel.domain.TrustLevels.Setting;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Reads and writes of {@code identity.users.trust_level} and {@code trust_level_locked}, in the caller's transaction. */
public interface TrustLevelStore {

    /** An account the nightly job recomputes: active, below level 3, not locked. */
    record Candidate(UUID id, int level, Instant createdAt) {}

    /** A live (not deleted) account with its trust level. */
    record LiveAccount(UUID id, String handle, Setting setting) {}

    /**
     * Up to {@code limit} candidates with an id above {@code afterId} (null: from the first), in id order (keyset).
     * Accounts at level 3, locked or not {@code ACTIVE} ({@code PENDING_VERIFICATION}, {@code DELETION_SCHEDULED},
     * {@code DELETED}) are left out.
     */
    List<Candidate> candidatesAfter(UUID afterId, int limit);

    /**
     * Sets the computed level only while the row is still a candidate at {@code from}, so an override or a status change
     * committed since the read wins; false when no row changed.
     */
    boolean updateComputed(UUID id, int from, int to, Instant now);

    /** The live account, its row locked ({@code FOR UPDATE}) until the transaction ends. */
    Optional<LiveAccount> lockLive(UUID id);

    Optional<LiveAccount> findLive(UUID id);

    void set(UUID id, Setting setting, Instant now, String actor);
}
