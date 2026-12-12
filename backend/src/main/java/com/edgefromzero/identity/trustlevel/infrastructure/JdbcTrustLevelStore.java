package com.edgefromzero.identity.trustlevel.infrastructure;

import com.edgefromzero.identity.trustlevel.application.TrustLevelStore;
import com.edgefromzero.identity.trustlevel.domain.TrustLevels;
import com.edgefromzero.identity.trustlevel.domain.TrustLevels.Setting;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
class JdbcTrustLevelStore implements TrustLevelStore {

    /** Only {@code ACTIVE} accounts are recomputed: {@code PENDING_VERIFICATION}, {@code DELETION_SCHEDULED}, {@code DELETED} are skipped. */
    private static final String CANDIDATE =
            "status = 'ACTIVE' AND trust_level < " + TrustLevels.MAX_LEVEL + " AND NOT trust_level_locked";

    private static final String SYSTEM = "system";

    private final JdbcTemplate jdbc;

    JdbcTrustLevelStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Candidate> candidatesAfter(UUID afterId, int limit) {
        RowMapper<Candidate> rowMapper = (rs, n) -> new Candidate(
                rs.getObject("id", UUID.class),
                rs.getInt("trust_level"),
                rs.getTimestamp("created_at").toInstant());
        if (afterId == null) {
            return jdbc.query(
                    "SELECT id, trust_level, created_at FROM identity.users WHERE " + CANDIDATE
                            + " ORDER BY id LIMIT ?",
                    rowMapper,
                    limit);
        }
        return jdbc.query(
                "SELECT id, trust_level, created_at FROM identity.users WHERE id > ? AND " + CANDIDATE
                        + " ORDER BY id LIMIT ?",
                rowMapper,
                afterId,
                limit);
    }

    @Override
    public boolean updateComputed(UUID id, int from, int to, Instant now) {
        return jdbc.update(
                        "UPDATE identity.users SET trust_level = ?, updated_at = ?, updated_by = ?, version = version + 1"
                                + " WHERE id = ? AND trust_level = ? AND " + CANDIDATE,
                        to,
                        Timestamp.from(now),
                        SYSTEM,
                        id,
                        from)
                == 1;
    }

    @Override
    public Optional<LiveAccount> lockLive(UUID id) {
        return live(id, " FOR UPDATE");
    }

    @Override
    public Optional<LiveAccount> findLive(UUID id) {
        return live(id, "");
    }

    @Override
    public void set(UUID id, Setting setting, Instant now, String actor) {
        jdbc.update(
                "UPDATE identity.users SET trust_level = ?, trust_level_locked = ?, updated_at = ?, updated_by = ?,"
                        + " version = version + 1 WHERE id = ?",
                setting.level(),
                setting.locked(),
                Timestamp.from(now),
                actor,
                id);
    }

    private Optional<LiveAccount> live(UUID id, String lock) {
        return jdbc
                .query(
                        "SELECT id, handle, trust_level, trust_level_locked FROM identity.users"
                                + " WHERE id = ? AND status <> 'DELETED'" + lock,
                        (rs, n) -> account(rs),
                        id)
                .stream()
                .findFirst();
    }

    private static LiveAccount account(ResultSet rs) throws SQLException {
        return new LiveAccount(
                rs.getObject("id", UUID.class),
                rs.getString("handle"),
                new Setting(rs.getInt("trust_level"), rs.getBoolean("trust_level_locked")));
    }
}
