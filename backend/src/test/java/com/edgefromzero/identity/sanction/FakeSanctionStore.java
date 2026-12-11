package com.edgefromzero.identity.sanction;

import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.sanction.application.ActiveBans;
import com.edgefromzero.identity.sanction.application.SanctionConflictException;
import com.edgefromzero.identity.sanction.application.SanctionStore;
import com.edgefromzero.identity.sanction.application.SanctionView;
import com.edgefromzero.identity.sanction.domain.SanctionKind;
import com.edgefromzero.identity.sanction.domain.SanctionTerms;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** In-memory {@link SanctionStore} that keeps the one-active-sanction-per-kind rule of the unique index. */
public class FakeSanctionStore implements SanctionStore, ActiveBans {

    /** A stored sanction row. */
    public static final class Row {
        public final UUID id;
        public final UUID userId;
        public final SanctionKind kind;
        public final String reason;
        public final Instant until;
        public final UUID issuedBy;
        public final Instant createdAt;
        public Instant liftedAt;
        public String liftedBy;

        Row(UUID id, UUID userId, SanctionKind kind, String reason, Instant until, UUID issuedBy, Instant createdAt) {
            this.id = id;
            this.userId = userId;
            this.kind = kind;
            this.reason = reason;
            this.until = until;
            this.issuedBy = issuedBy;
            this.createdAt = createdAt;
        }
    }

    private final Map<UUID, String> handles = new HashMap<>();
    private final Map<UUID, Set<Role>> roles = new HashMap<>();
    public final List<Row> rows = new ArrayList<>();

    public UUID add(String handle, Role... held) {
        var id = UUID.randomUUID();
        handles.put(id, handle);
        var set = EnumSet.noneOf(Role.class);
        set.addAll(Set.of(held));
        roles.put(id, set);
        return id;
    }

    public void markDeleted(UUID id) {
        handles.remove(id);
    }

    public void clear() {
        handles.clear();
        roles.clear();
        rows.clear();
    }

    public Row seed(UUID userId, SanctionKind kind, String reason, Instant until, UUID issuedBy, Instant at) {
        var row = new Row(UUID.randomUUID(), userId, kind, reason, until, issuedBy, at);
        rows.add(row);
        return row;
    }

    @Override
    public boolean isBanned(UUID userId, Instant now) {
        return rows.stream()
                .anyMatch(r -> r.userId.equals(userId)
                        && r.kind == SanctionKind.BAN
                        && SanctionTerms.isActive(r.until, r.liftedAt, now));
    }

    @Override
    public Optional<LiveAccount> findLive(UUID userId) {
        return handles.containsKey(userId)
                ? Optional.of(new LiveAccount(userId, handles.get(userId)))
                : Optional.empty();
    }

    @Override
    public Set<Role> rolesOf(UUID userId) {
        var copy = EnumSet.noneOf(Role.class);
        copy.addAll(roles.get(userId));
        return copy;
    }

    @Override
    public void liftExpired(UUID userId, SanctionKind kind, Instant now) {
        for (var row : rows) {
            if (row.userId.equals(userId)
                    && row.kind == kind
                    && row.liftedAt == null
                    && row.until != null
                    && !row.until.isAfter(now)) {
                row.liftedAt = now;
                row.liftedBy = "system";
            }
        }
    }

    @Override
    public Optional<SanctionView> findActive(UUID userId, SanctionKind kind, Instant now) {
        return rows.stream()
                .filter(r ->
                        r.userId.equals(userId) && r.kind == kind && SanctionTerms.isActive(r.until, r.liftedAt, now))
                .findFirst()
                .map(this::view);
    }

    @Override
    public void insert(
            UUID id, UUID userId, SanctionKind kind, String reason, Instant until, UUID issuedBy, Instant now) {
        if (rows.stream().anyMatch(r -> r.userId.equals(userId) && r.kind == kind && r.liftedAt == null)) {
            throw new SanctionConflictException(kind, null);
        }
        rows.add(new Row(id, userId, kind, reason, until, issuedBy, now));
    }

    @Override
    public boolean lift(UUID sanctionId, UUID liftedBy, Instant now) {
        for (var row : rows) {
            if (row.id.equals(sanctionId) && row.liftedAt == null) {
                row.liftedAt = now;
                row.liftedBy = liftedBy.toString();
                return true;
            }
        }
        return false;
    }

    @Override
    public List<SanctionView> activeByHandle(String handle, Instant now) {
        return rows.stream()
                .filter(r -> handle.equals(handles.get(r.userId)) && SanctionTerms.isActive(r.until, r.liftedAt, now))
                .sorted(Comparator.comparing((Row r) -> r.createdAt).reversed())
                .map(this::view)
                .toList();
    }

    private SanctionView view(Row row) {
        return new SanctionView(
                row.id, row.kind, row.reason, row.until, handles.getOrDefault(row.issuedBy, "?"), row.createdAt);
    }
}
