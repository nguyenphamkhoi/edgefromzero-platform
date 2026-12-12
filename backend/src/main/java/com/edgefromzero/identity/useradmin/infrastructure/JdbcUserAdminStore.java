package com.edgefromzero.identity.useradmin.infrastructure;

import com.edgefromzero.identity.useradmin.application.OauthLinkInfo;
import com.edgefromzero.identity.useradmin.application.SanctionEntry;
import com.edgefromzero.identity.useradmin.application.UserAdminStore;
import com.edgefromzero.identity.useradmin.application.UserFilter;
import com.edgefromzero.identity.useradmin.application.UserListItem;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcUserAdminStore implements UserAdminStore {

    private static final String ACTIVE_SANCTION = "EXISTS (SELECT 1 FROM identity.sanctions s WHERE s.user_id = u.id"
            + " AND s.kind = ? AND s.lifted_at IS NULL AND (s.until IS NULL OR s.until > ?))";
    private static final String UUID_TEXT = "'^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'";

    private final JdbcTemplate jdbc;

    JdbcUserAdminStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<LiveAccount> findLive(UUID id) {
        return jdbc
                .query(
                        "SELECT id, handle, email, display_name, email_verified_at FROM identity.users"
                                + " WHERE id = ? AND status <> 'DELETED'",
                        (rs, row) -> new LiveAccount(
                                rs.getObject("id", UUID.class),
                                rs.getString("handle"),
                                rs.getString("email"),
                                rs.getString("display_name"),
                                rs.getTimestamp("email_verified_at") != null),
                        id)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<Row> find(UUID id, Instant now) {
        var at = Timestamp.from(now);
        var rows = jdbc.query(
                select() + ", u.email_verified_at, u.trust_level, u.trust_level_locked FROM identity.users u"
                        + " WHERE u.id = ?",
                (rs, n) -> new Object[] {
                    item(rs),
                    instant(rs, "email_verified_at"),
                    rs.getInt("trust_level"),
                    rs.getBoolean("trust_level_locked")
                },
                "BAN",
                at,
                "MUTE",
                at,
                id);
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        var item = withRoles(List.of((UserListItem) rows.get(0)[0])).get(0);
        var row = rows.get(0);
        return Optional.of(new Row(item, (Instant) row[1], (Integer) row[2], (Boolean) row[3]));
    }

    @Override
    public List<UserListItem> search(UserFilter filter, Instant now, int page, int size) {
        var at = Timestamp.from(now);
        var args = new ArrayList<Object>(List.of("BAN", at, "MUTE", at));
        var sql = select() + " FROM identity.users u WHERE " + where(filter, at, args)
                + " ORDER BY u.created_at DESC, u.id DESC LIMIT ? OFFSET ?";
        args.add(size);
        args.add((long) page * size);
        return withRoles(jdbc.query(sql, (rs, n) -> item(rs), args.toArray()));
    }

    @Override
    public long count(UserFilter filter, Instant now) {
        var args = new ArrayList<Object>();
        var total = jdbc.queryForObject(
                "SELECT count(*) FROM identity.users u WHERE " + where(filter, Timestamp.from(now), args),
                Long.class,
                args.toArray());
        return total == null ? 0 : total;
    }

    @Override
    public List<OauthLinkInfo> oauthLinksOf(UUID id) {
        return jdbc.query(
                "SELECT provider, created_at FROM identity.oauth_links WHERE user_id = ? ORDER BY created_at, id",
                (rs, n) -> new OauthLinkInfo(
                        rs.getString("provider"), rs.getTimestamp("created_at").toInstant()),
                id);
    }

    @Override
    public List<SanctionEntry> sanctionsOf(UUID id, Instant now, int limit) {
        return jdbc.query(
                "SELECT s.id, s.kind, s.reason, s.until, COALESCE(i.handle, s.issued_by) AS issued_by, s.created_at,"
                        + " s.lifted_at, COALESCE(l.handle, s.lifted_by) AS lifted_by,"
                        + " (s.lifted_at IS NULL AND (s.until IS NULL OR s.until > ?)) AS active"
                        + " FROM identity.sanctions s"
                        + " LEFT JOIN identity.users i ON i.id = CASE WHEN s.issued_by ~ " + UUID_TEXT
                        + " THEN s.issued_by::uuid END"
                        + " LEFT JOIN identity.users l ON l.id = CASE WHEN s.lifted_by ~ " + UUID_TEXT
                        + " THEN s.lifted_by::uuid END"
                        + " WHERE s.user_id = ? ORDER BY s.created_at DESC, s.id DESC LIMIT ?",
                (rs, n) -> new SanctionEntry(
                        rs.getObject("id", UUID.class),
                        rs.getString("kind"),
                        rs.getString("reason"),
                        instant(rs, "until"),
                        rs.getString("issued_by"),
                        rs.getTimestamp("created_at").toInstant(),
                        instant(rs, "lifted_at"),
                        rs.getString("lifted_by"),
                        rs.getBoolean("active")),
                Timestamp.from(now),
                id,
                limit);
    }

    /** The select list; the first four parameters are the sanction kinds and the instant they are checked at. */
    private static String select() {
        return "SELECT u.id, u.email, u.handle, u.display_name, u.status, u.created_at, u.last_login_at," + " "
                + ACTIVE_SANCTION + " AS banned, " + ACTIVE_SANCTION + " AS muted";
    }

    private static String where(UserFilter filter, Timestamp at, List<Object> args) {
        var conditions = new ArrayList<String>();
        if (filter.status() != null) {
            conditions.add("u.status = ?");
            args.add(filter.status().name());
        } else {
            conditions.add("u.status <> 'DELETED'");
        }
        if (filter.q() != null) {
            var q = escapeLike(filter.q().toLowerCase(Locale.ROOT));
            conditions.add("(u.email LIKE ? ESCAPE '!' OR u.handle LIKE ? ESCAPE '!'"
                    + " OR u.display_name ILIKE ? ESCAPE '!')");
            args.add(q + "%");
            args.add(q + "%");
            args.add("%" + q + "%");
        }
        if (filter.role() != null) {
            conditions.add("EXISTS (SELECT 1 FROM identity.user_roles r WHERE r.user_id = u.id AND r.role = ?)");
            args.add(filter.role().name());
        }
        if (filter.sanction() != null) {
            conditions.add(ACTIVE_SANCTION);
            args.add(filter.sanction() == UserFilter.ActiveSanction.BANNED ? "BAN" : "MUTE");
            args.add(at);
        }
        return String.join(" AND ", conditions);
    }

    private static String escapeLike(String value) {
        return value.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    /** Roles of all the accounts in one query. */
    private List<UserListItem> withRoles(List<UserListItem> items) {
        if (items.isEmpty()) {
            return items;
        }
        var ids = items.stream().map(UserListItem::id).toList();
        var roles = new HashMap<UUID, List<String>>();
        jdbc.query(
                "SELECT user_id, role FROM identity.user_roles WHERE user_id IN (" + placeholders(ids) + ")"
                        + " ORDER BY role",
                rs -> {
                    roles.computeIfAbsent(rs.getObject("user_id", UUID.class), k -> new ArrayList<>())
                            .add(rs.getString("role"));
                },
                ids.toArray());
        return items.stream()
                .map(i -> new UserListItem(
                        i.id(),
                        i.email(),
                        i.handle(),
                        i.displayName(),
                        roles.getOrDefault(i.id(), List.of()),
                        i.status(),
                        i.banned(),
                        i.muted(),
                        i.createdAt(),
                        i.lastLoginAt()))
                .toList();
    }

    private static String placeholders(Collection<?> values) {
        return values.stream().map(v -> "?").collect(Collectors.joining(", "));
    }

    private static UserListItem item(ResultSet rs) throws SQLException {
        return new UserListItem(
                rs.getObject("id", UUID.class),
                rs.getString("email"),
                rs.getString("handle"),
                rs.getString("display_name"),
                List.of(),
                rs.getString("status"),
                rs.getBoolean("banned"),
                rs.getBoolean("muted"),
                rs.getTimestamp("created_at").toInstant(),
                instant(rs, "last_login_at"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        var value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
