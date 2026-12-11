package com.edgefromzero.identity.directory.infrastructure;

import com.edgefromzero.identity.facade.MemberTimeZones;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * {@link MemberTimeZones} in one statement per call (JRN-13 slice B): {@code identity.users.time_zone} of the accounts
 * that are not {@code DELETED}; every other id, and a zone the JVM cannot read, is {@code UTC}. A plain component, not a
 * {@code @Repository}: the refusal of too many ids stays an {@link IllegalArgumentException}.
 */
@Component
class JdbcMemberTimeZones implements MemberTimeZones {

    private static final String ZONES = "SELECT u.id, u.time_zone FROM identity.users u WHERE u.id = ANY (?)"
            + " AND u.status <> 'DELETED' AND u.time_zone IS NOT NULL";

    private final JdbcTemplate jdbc;

    JdbcMemberTimeZones(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<UUID, ZoneId> of(Set<UUID> ids) {
        if (ids.size() > MAX_IDS) {
            throw new IllegalArgumentException("At most " + MAX_IDS + " ids per call, got " + ids.size());
        }
        var result = new HashMap<UUID, ZoneId>();
        ids.forEach(id -> result.put(id, ZoneOffset.UTC));
        if (ids.isEmpty()) {
            return result;
        }
        jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement(ZONES);
                    statement.setArray(1, connection.createArrayOf("uuid", ids.toArray()));
                    return statement;
                },
                rs -> {
                    result.put(rs.getObject("id", UUID.class), zone(rs.getString("time_zone")));
                });
        return result;
    }

    private static ZoneId zone(String value) {
        try {
            return ZoneId.of(value.strip());
        } catch (DateTimeException unknown) {
            return ZoneOffset.UTC;
        }
    }
}
