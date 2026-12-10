package com.edgefromzero.identity.deletion;

import com.edgefromzero.identity.account.domain.AccountStatus;
import com.edgefromzero.identity.deletion.application.DeletionCancelStore;
import com.edgefromzero.identity.deletion.application.DeletionStore;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** An in-memory {@link DeletionStore} and {@link DeletionCancelStore}; an account it does not know is live. */
public class FakeDeletionStore implements DeletionStore, DeletionCancelStore {

    /** One account row. */
    public static final class Row {
        public AccountStatus status;
        public Instant dueAt;
        public boolean verified = true;
        public String email;
        public String handle;
        public String displayName = "Ada";
        public String timeZone;
        public String avatarKey;
        public boolean anonymised;
        public boolean rowsDeleted;
    }

    public final Map<UUID, Row> rows = new HashMap<>();
    public final Map<UUID, Instant> liveSessions = new HashMap<>();
    public final Map<UUID, List<String>> exportFiles = new HashMap<>();
    public final List<UUID> claimed = new ArrayList<>();

    public Row add(UUID id, String handle, AccountStatus status, Instant dueAt) {
        var row = new Row();
        row.status = status;
        row.dueAt = dueAt;
        row.handle = handle;
        row.email = handle + "@example.test";
        rows.put(id, row);
        return row;
    }

    @Override
    public Optional<LockedAccount> lockLive(UUID id) {
        var row = rows.get(id);
        if (row == null || row.status == AccountStatus.DELETED) {
            return Optional.empty();
        }
        return Optional.of(
                new LockedAccount(id, row.email, row.handle, row.displayName, row.timeZone, row.status, row.dueAt));
    }

    @Override
    public Optional<Instant> liveSessionCreatedAt(UUID userId, UUID sessionId) {
        return Optional.ofNullable(liveSessions.get(sessionId));
    }

    @Override
    public void schedule(UUID id, Instant dueAt, Instant now) {
        var row = rows.get(id);
        row.status = AccountStatus.DELETION_SCHEDULED;
        row.dueAt = dueAt;
    }

    @Override
    public Optional<String> cancelScheduled(UUID userId, Instant now) {
        var row = rows.get(userId);
        if (row == null || row.status != AccountStatus.DELETION_SCHEDULED || !row.dueAt.isAfter(now)) {
            return Optional.empty();
        }
        row.status = row.verified ? AccountStatus.ACTIVE : AccountStatus.PENDING_VERIFICATION;
        row.dueAt = null;
        return Optional.of(row.handle);
    }

    @Override
    public boolean graceOver(UUID userId, Instant now) {
        var row = rows.get(userId);
        return row != null
                && (row.status == AccountStatus.DELETED
                        || (row.status == AccountStatus.DELETION_SCHEDULED && !row.dueAt.isAfter(now)));
    }

    @Override
    public Optional<Due> claimNextDue(Instant now) {
        return rows.entrySet().stream()
                .filter(e -> e.getValue().status == AccountStatus.DELETION_SCHEDULED
                        && !e.getValue().dueAt.isAfter(now))
                .min(Map.Entry.comparingByValue(java.util.Comparator.comparing(r -> r.dueAt)))
                .map(e -> {
                    claimed.add(e.getKey());
                    return new Due(e.getKey(), e.getValue().email, e.getValue().avatarKey);
                });
    }

    @Override
    public void anonymise(UUID id, Instant now) {
        var row = rows.get(id);
        row.status = AccountStatus.DELETED;
        row.email = null;
        row.handle = null;
        row.displayName = "Deleted member";
        row.avatarKey = null;
        row.dueAt = null;
        row.anonymised = true;
    }

    @Override
    public List<String> deleteAccountRows(UUID id, String email) {
        rows.get(id).rowsDeleted = true;
        return exportFiles.getOrDefault(id, List.of());
    }
}
