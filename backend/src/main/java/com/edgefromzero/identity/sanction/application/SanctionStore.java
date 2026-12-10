package com.edgefromzero.identity.sanction.application;

import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.sanction.domain.SanctionKind;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Persistence of {@code identity.sanctions}; every call runs in the caller's transaction. */
public interface SanctionStore {

    /** A live (not deleted) account. */
    record LiveAccount(UUID id, String handle) {}

    Optional<LiveAccount> findLive(UUID userId);

    Set<Role> rolesOf(UUID userId);

    /** Marks a sanction of this kind that ran out but was never lifted as lifted by {@code system}. */
    void liftExpired(UUID userId, SanctionKind kind, Instant now);

    Optional<SanctionView> findActive(UUID userId, SanctionKind kind, Instant now);

    /** Throws {@link SanctionConflictException} when the account already has an active sanction of the kind. */
    void insert(UUID id, UUID userId, SanctionKind kind, String reason, Instant until, UUID issuedBy, Instant now);

    /** Lifts one sanction; false when it was lifted in the meantime. */
    boolean lift(UUID sanctionId, UUID liftedBy, Instant now);

    /** The active sanctions of the account with this handle, newest first (empty for an unknown handle). */
    List<SanctionView> activeByHandle(String handle, Instant now);
}
