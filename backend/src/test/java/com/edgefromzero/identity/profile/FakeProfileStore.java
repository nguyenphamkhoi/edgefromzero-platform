package com.edgefromzero.identity.profile;

import com.edgefromzero.identity.account.application.AccountConflictException;
import com.edgefromzero.identity.profile.application.ProfileStore;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** An in-memory {@link ProfileStore} for tests of the application and web layers. */
public class FakeProfileStore implements ProfileStore {

    private final Map<UUID, Row> rows = new HashMap<>();
    private final Map<UUID, Set<String>> roles = new HashMap<>();

    public void clear() {
        rows.clear();
        roles.clear();
    }

    /** Adds an ACTIVE account created at {@code createdAt}; returns its id. */
    public UUID add(String handle, Instant createdAt, Instant handleChangedAt, String... roleNames) {
        var id = UUID.randomUUID();
        put(new Row(
                id,
                handle + "@example.com",
                true,
                handle,
                "Name of " + handle,
                null,
                null,
                null,
                null,
                1,
                "ACTIVE",
                handleChangedAt,
                createdAt));
        roles.put(id, Set.of(roleNames));
        return id;
    }

    public void put(Row row) {
        rows.put(row.id(), row);
    }

    public Row row(UUID id) {
        return rows.get(id);
    }

    public void markDeleted(UUID id) {
        rows.remove(id);
    }

    @Override
    public Optional<Row> findLiveForUpdate(UUID userId) {
        return findLive(userId);
    }

    @Override
    public Optional<Row> findLive(UUID userId) {
        return Optional.ofNullable(rows.get(userId));
    }

    @Override
    public Optional<Row> findLiveByHandle(String handle) {
        return rows.values().stream().filter(r -> handle.equals(r.handle())).findFirst();
    }

    @Override
    public Set<String> roleNames(UUID userId) {
        return roles.getOrDefault(userId, Set.of());
    }

    @Override
    public void update(UUID userId, Update update, Instant now) {
        var old = rows.get(userId);
        if (rows.values().stream()
                .anyMatch(r -> !r.id().equals(userId) && update.handle().equals(r.handle()))) {
            throw new AccountConflictException(AccountConflictException.Field.HANDLE, new RuntimeException("dup"));
        }
        put(new Row(
                old.id(),
                old.email(),
                old.emailVerified(),
                update.handle(),
                update.displayName(),
                update.bio(),
                update.websiteUrl(),
                update.timeZone(),
                old.avatarKey(),
                old.trustLevel(),
                old.status(),
                update.handleChangedAt(),
                old.createdAt()));
    }

    @Override
    public void setAvatarKey(UUID userId, String avatarKey, Instant now) {
        var old = rows.get(userId);
        put(new Row(
                old.id(),
                old.email(),
                old.emailVerified(),
                old.handle(),
                old.displayName(),
                old.bio(),
                old.websiteUrl(),
                old.timeZone(),
                avatarKey,
                old.trustLevel(),
                old.status(),
                old.handleChangedAt(),
                old.createdAt()));
    }
}
