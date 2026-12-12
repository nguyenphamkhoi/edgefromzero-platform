package com.edgefromzero.identity.sanction.infrastructure;

import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.sanction.application.ActiveBans;
import com.edgefromzero.identity.sanction.application.ActiveMute;
import com.edgefromzero.identity.sanction.application.ActiveMuteStore;
import com.edgefromzero.identity.sanction.application.SanctionConflictException;
import com.edgefromzero.identity.sanction.application.SanctionStore;
import com.edgefromzero.identity.sanction.application.SanctionView;
import com.edgefromzero.identity.sanction.domain.SanctionKind;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Repository;

@Repository
class JdbcSanctionStore implements SanctionStore, ActiveBans, ActiveMuteStore {

    static final String ACTIVE_CONSTRAINT = "sanctions_active_uq";
    private static final String ACTIVE = "s.lifted_at IS NULL AND (s.until IS NULL OR s.until > ?)";
    // issued_by holds the issuer's account id as text; the join shows the handle (the raw value when it is no id).
    private static final String ISSUER_JOIN = " LEFT JOIN identity.users i ON i.id = CASE WHEN s.issued_by"
            + " ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' THEN s.issued_by::uuid END";
    private static final String SELECT =
            "SELECT s.id, s.kind, s.reason, s.until, COALESCE(i.handle, s.issued_by) AS issued_by, s.created_at"
                    + " FROM identity.sanctions s" + ISSUER_JOIN;

    // ADM-04: active Mutes of live accounts; the optional text filter is appended by activeMuteFilter.
    private static final String MUTES_FROM = " FROM identity.sanctions s JOIN identity.users t ON t.id = s.user_id";
    private static final String ACTIVE_MUTES_WHERE = " WHERE s.kind = 'MUTE' AND t.status <> 'DELETED' AND " + ACTIVE;

    private final JdbcTemplate jdbc;

    JdbcSanctionStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean isBanned(UUID userId, Instant now) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM identity.sanctions s WHERE s.user_id = ? AND s.kind = 'BAN' AND " + ACTIVE
                        + ")",
                Boolean.class,
                userId,
                Timestamp.from(now)));
    }

    @Override
    public Optional<LiveAccount> findLive(UUID userId) {
        return jdbc
                .query(
                        "SELECT id, handle FROM identity.users WHERE id = ? AND status <> 'DELETED'",
                        (rs, row) -> new LiveAccount(rs.getObject("id", UUID.class), rs.getString("handle")),
                        userId)
                .stream()
                .findFirst();
    }

    @Override
    public Set<Role> rolesOf(UUID userId) {
        var roles = EnumSet.noneOf(Role.class);
        jdbc.query(
                "SELECT role FROM identity.user_roles WHERE user_id = ?",
                rs -> {
                    roles.add(Role.valueOf(rs.getString(1)));
                },
                userId);
        return roles;
    }

    @Override
    public void liftExpired(UUID userId, SanctionKind kind, Instant now) {
        var at = Timestamp.from(now);
        jdbc.update(
                "UPDATE identity.sanctions SET lifted_at = ?, lifted_by = 'system', updated_at = ?,"
                        + " updated_by = 'system' WHERE user_id = ? AND kind = ? AND lifted_at IS NULL"
                        + " AND until IS NOT NULL AND until <= ?",
                at,
                at,
                userId,
                kind.name(),
                at);
    }

    @Override
    public Optional<SanctionView> findActive(UUID userId, SanctionKind kind, Instant now) {
        return jdbc
                .query(
                        SELECT + " WHERE s.user_id = ? AND s.kind = ? AND " + ACTIVE,
                        JdbcSanctionStore::view,
                        userId,
                        kind.name(),
                        Timestamp.from(now))
                .stream()
                .findFirst();
    }

    @Override
    public void insert(
            UUID id, UUID userId, SanctionKind kind, String reason, Instant until, UUID issuedBy, Instant now) {
        var at = Timestamp.from(now);
        try {
            jdbc.update(
                    "INSERT INTO identity.sanctions (id, created_at, updated_at, created_by, updated_by, user_id, kind,"
                            + " reason, until, issued_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    id,
                    at,
                    at,
                    issuedBy.toString(),
                    issuedBy.toString(),
                    userId,
                    kind.name(),
                    reason,
                    until == null ? null : Timestamp.from(until),
                    issuedBy.toString());
        } catch (DuplicateKeyException duplicate) {
            if (duplicate.getMessage() != null && duplicate.getMessage().contains(ACTIVE_CONSTRAINT)) {
                throw new SanctionConflictException(kind, duplicate);
            }
            throw duplicate;
        }
    }

    @Override
    public boolean lift(UUID sanctionId, UUID liftedBy, Instant now) {
        var at = Timestamp.from(now);
        return jdbc.update(
                        "UPDATE identity.sanctions SET lifted_at = ?, lifted_by = ?, updated_at = ?, updated_by = ?"
                                + " WHERE id = ? AND lifted_at IS NULL",
                        at,
                        liftedBy.toString(),
                        at,
                        liftedBy.toString(),
                        sanctionId)
                > 0;
    }

    @Override
    public List<SanctionView> activeByHandle(String handle, Instant now) {
        return jdbc.query(
                SELECT + " JOIN identity.users t ON t.id = s.user_id WHERE t.handle = ? AND t.status <> 'DELETED'"
                        + " AND " + ACTIVE + " ORDER BY s.created_at DESC, s.id DESC",
                JdbcSanctionStore::view,
                handle,
                Timestamp.from(now));
    }

    @Override
    public List<ActiveMute> activeMutes(@Nullable String q, Instant now, long offset, int limit) {
        var args = new ArrayList<Object>();
        var sql = "SELECT t.id AS user_id, t.handle, t.display_name, s.reason, s.until,"
                + " COALESCE(i.handle, s.issued_by) AS issued_by, s.created_at"
                + MUTES_FROM
                + ISSUER_JOIN
                + ACTIVE_MUTES_WHERE
                + activeMuteFilter(q, now, args)
                + " ORDER BY s.until ASC NULLS LAST, s.id ASC LIMIT ? OFFSET ?";
        args.add(limit);
        args.add(offset);
        return jdbc.query(
                sql,
                (rs, row) -> {
                    var until = rs.getTimestamp("until");
                    return new ActiveMute(
                            rs.getObject("user_id", UUID.class),
                            rs.getString("handle"),
                            rs.getString("display_name"),
                            rs.getString("reason"),
                            until == null ? null : until.toInstant(),
                            rs.getString("issued_by"),
                            rs.getTimestamp("created_at").toInstant());
                },
                args.toArray());
    }

    @Override
    public long countActiveMutes(@Nullable String q, Instant now) {
        var args = new ArrayList<Object>();
        var sql = "SELECT count(*)" + MUTES_FROM + ACTIVE_MUTES_WHERE + activeMuteFilter(q, now, args);
        var count = jdbc.queryForObject(sql, Long.class, args.toArray());
        return count == null ? 0 : count;
    }

    /** Adds the arguments of {@link #ACTIVE_MUTES_WHERE} and returns the text condition (empty without {@code q}). */
    private static String activeMuteFilter(@Nullable String q, Instant now, List<Object> args) {
        args.add(Timestamp.from(now));
        if (q == null) {
            return "";
        }
        var pattern = "%" + q.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        args.add(pattern);
        args.add(pattern);
        return " AND (t.handle ILIKE ? ESCAPE '!' OR t.display_name ILIKE ? ESCAPE '!')";
    }

    private static SanctionView view(ResultSet rs, int row) throws SQLException {
        var until = rs.getTimestamp("until");
        return new SanctionView(
                rs.getObject("id", UUID.class),
                SanctionKind.valueOf(rs.getString("kind")),
                rs.getString("reason"),
                until == null ? null : until.toInstant(),
                rs.getString("issued_by"),
                rs.getTimestamp("created_at").toInstant());
    }
}
