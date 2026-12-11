package com.edgefromzero.identity.directory.infrastructure;

import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * {@link MemberDirectory} in one statement per call: the live accounts, their roles and the end of an active Mute
 * (CMS-01 slice B); the live, unbanned holders of a role (FRM-12, the same active-Ban test as {@code MemberContacts}). A deleted account is left out, so a caller shows it as gone. A plain component, not a
 * {@code @Repository}: the refusal of too many ids stays an {@link IllegalArgumentException}.
 */
@Component
class JdbcMemberDirectory implements MemberDirectory {

    /** The module prefix of avatar keys ({@code public/identity/avatars/…}). */
    private static final String AVATAR_PREFIX = "identity";

    private static final String SELECT = "SELECT u.id, u.handle, u.display_name, u.avatar_key, u.trust_level,"
            + " ARRAY(SELECT r.role FROM identity.user_roles r WHERE r.user_id = u.id) AS roles,"
            + " (SELECT max(s.until) FROM identity.sanctions s WHERE s.user_id = u.id AND s.kind = 'MUTE'"
            + " AND s.lifted_at IS NULL AND s.until > ?) AS muted_until"
            + " FROM identity.users u WHERE u.status <> 'DELETED' AND ";
    private static final String FIND = SELECT + "u.id = ANY (?)";
    /** Handles are stored in lower case (the Handle rule), so the live-handle index serves the match. */
    private static final String FIND_BY_HANDLES = SELECT + "u.handle = ANY (?)";

    private static final String STAFF =
            "SELECT u.id FROM identity.users u JOIN identity.user_roles r ON r.user_id = u.id"
                    + " WHERE r.role = ? AND u.status <> 'DELETED' AND NOT EXISTS (SELECT 1 FROM identity.sanctions s"
                    + " WHERE s.user_id = u.id AND s.kind = 'BAN' AND s.lifted_at IS NULL AND (s.until IS NULL OR s.until > ?))";

    private final JdbcTemplate jdbc;
    private final Clock clock;

    JdbcMemberDirectory(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    public Map<UUID, Member> find(Set<UUID> ids) {
        if (ids.size() > MAX_IDS) {
            throw new IllegalArgumentException("At most " + MAX_IDS + " ids per call, got " + ids.size());
        }
        var result = new HashMap<UUID, Member>();
        if (ids.isEmpty()) {
            return result;
        }
        var now = Timestamp.from(clock.instant());
        jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement(FIND);
                    statement.setTimestamp(1, now);
                    statement.setArray(2, connection.createArrayOf("uuid", ids.toArray()));
                    return statement;
                },
                rs -> {
                    var member = member(rs);
                    result.put(member.id(), member);
                });
        return result;
    }

    @Override
    public Map<String, Member> findByHandles(Set<String> handles) {
        if (handles.size() > MAX_IDS) {
            throw new IllegalArgumentException("At most " + MAX_IDS + " handles per call, got " + handles.size());
        }
        var result = new HashMap<String, Member>();
        if (handles.isEmpty()) {
            return result;
        }
        var lowerCase =
                handles.stream().map(handle -> handle.toLowerCase(Locale.ROOT)).toArray();
        var now = Timestamp.from(clock.instant());
        jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement(FIND_BY_HANDLES);
                    statement.setTimestamp(1, now);
                    statement.setArray(2, connection.createArrayOf("varchar", lowerCase));
                    return statement;
                },
                rs -> {
                    var member = member(rs);
                    result.put(member.handle(), member);
                });
        return result;
    }

    @Override
    public Set<UUID> staffWith(String role) {
        var name = Role.valueOf(role).name();
        return new HashSet<>(jdbc.queryForList(STAFF, UUID.class, name, Timestamp.from(clock.instant())));
    }

    private static Member member(ResultSet rs) throws SQLException {
        var avatarKey = rs.getString("avatar_key");
        var mutedUntil = rs.getTimestamp("muted_until");
        return new Member(
                rs.getObject("id", UUID.class),
                rs.getString("handle"),
                rs.getString("display_name"),
                avatarKey == null
                        ? null
                        : StorageKey.parse(avatarKey, AVATAR_PREFIX).publicUrl(),
                rs.getInt("trust_level"),
                roles(rs.getArray("roles")),
                mutedUntil == null ? null : mutedUntil.toInstant());
    }

    private static Set<String> roles(Array array) throws SQLException {
        var roles = new HashSet<String>();
        if (array != null) {
            for (var role : (Object[]) array.getArray()) {
                roles.add((String) role);
            }
        }
        return roles;
    }
}
