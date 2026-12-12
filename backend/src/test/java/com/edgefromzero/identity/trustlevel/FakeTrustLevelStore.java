package com.edgefromzero.identity.trustlevel;

import com.edgefromzero.identity.trustlevel.application.TrustLevelStore;
import com.edgefromzero.identity.trustlevel.domain.TrustLevels.Setting;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/** {@code identity.users}' trust columns in memory, ordered by id like the keyset query. */
public final class FakeTrustLevelStore implements TrustLevelStore {

    public static final class Row {
        public final UUID id;
        public final String handle;
        public final String status;
        public final Instant createdAt;
        public int level;
        public boolean locked;

        Row(UUID id, String handle, String status, Instant createdAt, int level, boolean locked) {
            this.id = id;
            this.handle = handle;
            this.status = status;
            this.createdAt = createdAt;
            this.level = level;
            this.locked = locked;
        }

        boolean candidate() {
            return status.equals("ACTIVE") && level < 3 && !locked;
        }
    }

    public final TreeMap<UUID, Row> rows = new TreeMap<>();

    public Row add(String status, Instant createdAt, int level, boolean locked) {
        var id = UUID.randomUUID();
        var row = new Row(id, "h" + id.toString().substring(0, 8), status, createdAt, level, locked);
        rows.put(id, row);
        return row;
    }

    @Override
    public List<Candidate> candidatesAfter(UUID afterId, int limit) {
        var tail = afterId == null ? rows : rows.tailMap(afterId, false);
        return tail.values().stream()
                .filter(Row::candidate)
                .limit(limit)
                .map(r -> new Candidate(r.id, r.level, r.createdAt))
                .toList();
    }

    @Override
    public boolean updateComputed(UUID id, int from, int to, Instant now) {
        var row = rows.get(id);
        if (row == null || !row.candidate() || row.level != from) {
            return false;
        }
        row.level = to;
        return true;
    }

    @Override
    public Optional<LiveAccount> lockLive(UUID id) {
        return findLive(id);
    }

    @Override
    public Optional<LiveAccount> findLive(UUID id) {
        return Optional.ofNullable(rows.get(id))
                .filter(r -> !r.status.equals("DELETED"))
                .map(r -> new LiveAccount(r.id, r.handle, new Setting(r.level, r.locked)));
    }

    @Override
    public void set(UUID id, Setting setting, Instant now, String actor) {
        var row = rows.get(id);
        row.level = setting.level();
        row.locked = setting.locked();
    }
}
