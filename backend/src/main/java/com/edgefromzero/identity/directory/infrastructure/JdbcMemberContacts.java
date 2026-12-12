package com.edgefromzero.identity.directory.infrastructure;

import com.edgefromzero.identity.facade.MemberContacts;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

/**
 * {@link MemberContacts} in one statement per call (NTF-01 slice B, NTF-05 slice B): {@code ACTIVE} accounts with
 * {@code email_verified_at} set and without an active Ban ({@code lifted_at IS NULL AND (until IS NULL OR until > now)}).
 * A plain component, not a {@code @Repository}: the refusal of too many ids stays an {@link IllegalArgumentException}.
 */
@Component
class JdbcMemberContacts implements MemberContacts {

    private static final String CONTACTABLE = " u.status = 'ACTIVE' AND u.email_verified_at IS NOT NULL"
            + " AND NOT EXISTS (SELECT 1 FROM identity.sanctions s WHERE s.user_id = u.id AND s.kind = 'BAN'"
            + " AND s.lifted_at IS NULL AND (s.until IS NULL OR s.until > ?))";
    private static final String EMAILS =
            "SELECT u.id, u.email FROM identity.users u WHERE u.id = ANY (?) AND" + CONTACTABLE;
    private static final String VERIFIED_AFTER =
            "SELECT u.id, u.email FROM identity.users u WHERE u.id > ? AND" + CONTACTABLE + " ORDER BY u.id LIMIT ?";
    private static final String VERIFIED_FIRST =
            "SELECT u.id, u.email FROM identity.users u WHERE" + CONTACTABLE + " ORDER BY u.id LIMIT ?";

    private final JdbcTemplate jdbc;
    private final Clock clock;

    JdbcMemberContacts(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    public Map<UUID, String> emailsOf(Set<UUID> ids) {
        if (ids.size() > MAX_IDS) {
            throw new IllegalArgumentException("At most " + MAX_IDS + " ids per call, got " + ids.size());
        }
        var result = new HashMap<UUID, String>();
        if (ids.isEmpty()) {
            return result;
        }
        var now = Timestamp.from(clock.instant());
        jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement(EMAILS);
                    statement.setArray(1, connection.createArrayOf("uuid", ids.toArray()));
                    statement.setTimestamp(2, now);
                    return statement;
                },
                rs -> {
                    result.put(rs.getObject("id", UUID.class), rs.getString("email"));
                });
        return result;
    }

    @Override
    public List<Contact> verifiedMembers(UUID afterId, int limit) {
        if (limit < 1 || limit > MAX_IDS) {
            throw new IllegalArgumentException("A limit from 1 to " + MAX_IDS + ", got " + limit);
        }
        var now = Timestamp.from(clock.instant());
        RowMapper<Contact> contact = (rs, row) -> new Contact(rs.getObject("id", UUID.class), rs.getString("email"));
        return afterId == null
                ? jdbc.query(VERIFIED_FIRST, contact, now, limit)
                : jdbc.query(VERIFIED_AFTER, contact, afterId, now, limit);
    }
}
