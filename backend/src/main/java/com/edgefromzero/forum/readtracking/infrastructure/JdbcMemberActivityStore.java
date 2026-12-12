package com.edgefromzero.forum.readtracking.infrastructure;

import com.edgefromzero.forum.readtracking.application.MemberActivityStore;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@link MemberActivityStore} with plain SQL: one upsert per visit, one conditional {@code UPDATE} per Reading minute. */
@Repository
class JdbcMemberActivityStore implements MemberActivityStore {

    private final JdbcTemplate jdbc;

    JdbcMemberActivityStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void recordVisit(UUID userId, LocalDate day) {
        jdbc.update(
                "INSERT INTO forum.member_activity (user_id, days_visited, read_minutes, last_seen_on)"
                        + " VALUES (?, 1, 0, ?) ON CONFLICT (user_id) DO UPDATE"
                        + " SET days_visited = forum.member_activity.days_visited + 1,"
                        + " last_seen_on = EXCLUDED.last_seen_on"
                        + " WHERE forum.member_activity.last_seen_on < EXCLUDED.last_seen_on",
                userId,
                Date.valueOf(day));
    }

    @Override
    public boolean countReadingMinute(UUID userId, Instant at, Instant countedBy) {
        return jdbc.update(
                        "UPDATE forum.member_activity SET read_minutes = read_minutes + 1, last_counted_at = ?"
                                + " WHERE user_id = ? AND (last_counted_at IS NULL OR last_counted_at <= ?)",
                        Timestamp.from(at),
                        userId,
                        Timestamp.from(countedBy))
                == 1;
    }

    @Override
    public Optional<ExportedActivity> find(UUID userId) {
        return jdbc
                .query(
                        "SELECT days_visited, read_minutes, last_seen_on FROM forum.member_activity WHERE user_id = ?",
                        (rs, row) -> new ExportedActivity(
                                rs.getInt("days_visited"),
                                rs.getInt("read_minutes"),
                                rs.getObject("last_seen_on", LocalDate.class)),
                        userId)
                .stream()
                .findFirst();
    }

    @Override
    public Map<UUID, ExportedActivity> visitsOf(Collection<UUID> userIds) {
        var result = new HashMap<UUID, ExportedActivity>();
        if (userIds.isEmpty()) {
            return result;
        }
        jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement(
                            "SELECT user_id, days_visited, read_minutes, last_seen_on FROM forum.member_activity"
                                    + " WHERE user_id = ANY (?)");
                    statement.setArray(1, connection.createArrayOf("uuid", userIds.toArray()));
                    return statement;
                },
                rs -> {
                    result.put(
                            rs.getObject("user_id", UUID.class),
                            new ExportedActivity(
                                    rs.getInt("days_visited"),
                                    rs.getInt("read_minutes"),
                                    rs.getObject("last_seen_on", LocalDate.class)));
                });
        return result;
    }

    @Override
    public int delete(UUID userId) {
        return jdbc.update("DELETE FROM forum.member_activity WHERE user_id = ?", userId);
    }
}
