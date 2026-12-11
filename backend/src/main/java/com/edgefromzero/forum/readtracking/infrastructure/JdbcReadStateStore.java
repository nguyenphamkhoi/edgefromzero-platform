package com.edgefromzero.forum.readtracking.infrastructure;

import com.edgefromzero.forum.readtracking.application.FirstUnread;
import com.edgefromzero.forum.readtracking.application.ReadState;
import com.edgefromzero.forum.readtracking.application.ReadStateStore;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * {@link ReadStateStore} with plain SQL. A shown Reply is {@code VISIBLE} (deleted placeholders included); an Unread Reply
 * is shown, not deleted and numbered above the position.
 */
@Repository
class JdbcReadStateStore implements ReadStateStore {

    private static final String UNREAD = "r.status = 'VISIBLE' AND r.deleted_at IS NULL";

    private static final String UPSERT_TAIL = " ON CONFLICT (user_id, thread_id) DO UPDATE"
            + " SET last_read_number = GREATEST(forum.read_states.last_read_number, EXCLUDED.last_read_number),"
            + " updated_at = EXCLUDED.updated_at"
            + " WHERE EXCLUDED.last_read_number > forum.read_states.last_read_number";

    private final JdbcTemplate jdbc;

    JdbcReadStateStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<SeenThread> findSeenThread(long threadNumber) {
        return jdbc
                .query(
                        "SELECT t.id, (SELECT coalesce(max(r.number), 0) FROM forum.replies r WHERE r.thread_id = t.id"
                                + " AND r.status = 'VISIBLE') AS highest FROM forum.threads t"
                                + " WHERE t.number = ? AND t.status = 'VISIBLE' AND t.deleted_at IS NULL",
                        (rs, row) -> new SeenThread(rs.getObject("id", UUID.class), rs.getInt("highest")),
                        threadNumber)
                .stream()
                .findFirst();
    }

    @Override
    public void advance(UUID userId, UUID threadId, int lastReadNumber, Instant at) {
        var now = Timestamp.from(at);
        jdbc.update(
                "INSERT INTO forum.read_states (user_id, thread_id, last_read_number, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, ?)" + UPSERT_TAIL,
                userId,
                threadId,
                lastReadNumber,
                now,
                now);
    }

    @Override
    public void advanceAuthor(UUID userId, UUID threadId, int replyNumber, Instant at) {
        var now = Timestamp.from(at);
        jdbc.update(
                "INSERT INTO forum.read_states (user_id, thread_id, last_read_number, created_at, updated_at)"
                        + " SELECT ?, ?, ?, ?, ? WHERE NOT EXISTS (SELECT 1 FROM forum.replies r WHERE r.thread_id = ?"
                        + " AND " + UNREAD + " AND r.number < ? AND r.number > coalesce((SELECT s.last_read_number"
                        + " FROM forum.read_states s WHERE s.user_id = ? AND s.thread_id = ?), 0))" + UPSERT_TAIL,
                userId,
                threadId,
                replyNumber,
                now,
                now,
                threadId,
                replyNumber,
                userId,
                threadId);
    }

    @Override
    public Map<UUID, ReadState> readStates(UUID userId, Collection<UUID> threadIds) {
        var result = new HashMap<UUID, ReadState>();
        jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement("SELECT t.id, s.last_read_number, count(r.id) AS unread"
                            + " FROM unnest(?::uuid[]) AS t(id)"
                            + " LEFT JOIN forum.read_states s ON s.thread_id = t.id AND s.user_id = ?"
                            + " LEFT JOIN forum.replies r ON r.thread_id = t.id AND " + UNREAD
                            + " AND r.number > coalesce(s.last_read_number, 0)"
                            + " GROUP BY t.id, s.last_read_number");
                    statement.setArray(1, connection.createArrayOf("uuid", threadIds.toArray()));
                    statement.setObject(2, userId);
                    return statement;
                },
                rs -> {
                    result.put(
                            rs.getObject("id", UUID.class),
                            new ReadState(rs.getObject("last_read_number", Integer.class), rs.getInt("unread")));
                });
        return result;
    }

    @Override
    public Optional<FirstUnread> firstUnread(UUID userId, UUID threadId, int pageSize) {
        return jdbc
                .query(
                        "SELECT f.number, (SELECT count(*) FROM forum.replies b WHERE b.thread_id = ?"
                                + " AND b.status = 'VISIBLE' AND b.number < f.number) AS before"
                                + " FROM (SELECT min(r.number) AS number FROM forum.replies r WHERE r.thread_id = ?"
                                + " AND " + UNREAD + " AND r.number > coalesce((SELECT s.last_read_number"
                                + " FROM forum.read_states s WHERE s.user_id = ? AND s.thread_id = ?), 0)) f"
                                + " WHERE f.number IS NOT NULL",
                        (rs, row) -> new FirstUnread(rs.getInt("number"), (int) (rs.getLong("before") / pageSize)),
                        threadId,
                        threadId,
                        userId,
                        threadId)
                .stream()
                .findFirst();
    }

    @Override
    public int deleteOf(UUID userId) {
        return jdbc.update("DELETE FROM forum.read_states WHERE user_id = ?", userId);
    }

    @Override
    public List<ExportedReadThread> readThreadsOf(UUID userId) {
        return jdbc.query(
                "SELECT t.number, s.last_read_number FROM forum.read_states s"
                        + " JOIN forum.threads t ON t.id = s.thread_id WHERE s.user_id = ? ORDER BY t.number",
                (rs, row) -> new ExportedReadThread(rs.getLong("number"), rs.getInt("last_read_number")),
                userId);
    }
}
