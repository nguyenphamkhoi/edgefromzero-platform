package com.edgefromzero.identity.useradmin.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Reads of {@code identity.users} and its satellites for user management; every call runs in the caller's transaction. */
public interface UserAdminStore {

    /** A live (not deleted) account. */
    record LiveAccount(UUID id, String handle, String email, String displayName, boolean emailVerified) {}

    /** An account row of any status with the instant its address was verified and its trust level (IDN-15). */
    record Row(UserListItem item, Instant emailVerifiedAt, int trustLevel, boolean trustLevelLocked) {}

    Optional<LiveAccount> findLive(UUID id);

    Optional<Row> find(UUID id, Instant now);

    /** One page, newest account first, with roles and active sanctions fetched in batched queries. */
    List<UserListItem> search(UserFilter filter, Instant now, int page, int size);

    long count(UserFilter filter, Instant now);

    /** The sign-in providers linked to the account, oldest link first. */
    List<OauthLinkInfo> oauthLinksOf(UUID id);

    /** Every sanction of the account, newest first, at most {@code limit}. */
    List<SanctionEntry> sanctionsOf(UUID id, Instant now, int limit);
}
