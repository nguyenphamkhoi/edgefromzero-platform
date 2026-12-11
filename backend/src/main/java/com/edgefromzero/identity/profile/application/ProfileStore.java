package com.edgefromzero.identity.profile.application;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Persistence of the profile columns of {@code identity.users}. */
public interface ProfileStore {

    /** A row of a live (not deleted) account; the optional columns are null when empty. */
    record Row(
            UUID id,
            String email,
            boolean emailVerified,
            String handle,
            String displayName,
            String bio,
            String websiteUrl,
            String timeZone,
            String avatarKey,
            int trustLevel,
            String status,
            Instant handleChangedAt,
            Instant createdAt) {}

    /** The new column values; {@code handleChangedAt} is the row's own value unless the handle changed. */
    record Update(
            String displayName,
            String handle,
            String bio,
            String websiteUrl,
            String timeZone,
            Instant handleChangedAt) {}

    /** Locks the row for the rest of the transaction. */
    Optional<Row> findLiveForUpdate(UUID userId);

    Optional<Row> findLive(UUID userId);

    Optional<Row> findLiveByHandle(String handle);

    Set<String> roleNames(UUID userId);

    /** Throws {@link com.edgefromzero.identity.account.application.AccountConflictException} on a taken handle. */
    void update(UUID userId, Update update, Instant now);

    void setAvatarKey(UUID userId, String avatarKey, Instant now);
}
