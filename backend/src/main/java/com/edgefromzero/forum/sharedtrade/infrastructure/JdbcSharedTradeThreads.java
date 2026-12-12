package com.edgefromzero.forum.sharedtrade.infrastructure;

import com.edgefromzero.forum.facade.SharedTradeThreads;
import com.edgefromzero.forum.sharedtrade.application.SharedTradeThreadStore;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * {@link SharedTradeThreadStore} and the facade {@link SharedTradeThreads} over {@code forum.shared_trade_threads}
 * joined with {@code forum.threads}; the facade sees visible, not deleted Threads only.
 */
@Component
class JdbcSharedTradeThreads implements SharedTradeThreadStore, SharedTradeThreads {

    private final JdbcTemplate jdbc;

    JdbcSharedTradeThreads(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<UUID> threadOf(UUID shareId) {
        return jdbc
                .query(
                        "SELECT thread_id FROM forum.shared_trade_threads WHERE share_id = ?",
                        (rs, row) -> rs.getObject("thread_id", UUID.class),
                        shareId)
                .stream()
                .findFirst();
    }

    @Override
    public boolean link(UUID shareId, UUID threadId, Instant now) {
        return jdbc.update(
                        "INSERT INTO forum.shared_trade_threads (share_id, thread_id, created_at) VALUES (?, ?, ?)"
                                + " ON CONFLICT (share_id) DO NOTHING",
                        shareId,
                        threadId,
                        Timestamp.from(now))
                == 1;
    }

    @Override
    public Map<UUID, ThreadRef> threadsOf(Set<UUID> shareIds) {
        if (shareIds.size() > MAX_IDS) {
            throw new IllegalArgumentException("At most " + MAX_IDS + " share ids per call");
        }
        var found = new HashMap<UUID, ThreadRef>();
        if (shareIds.isEmpty()) {
            return found;
        }
        var args = new ArrayList<Object>(shareIds);
        jdbc.query(
                "SELECT s.share_id, t.number, t.slug FROM forum.shared_trade_threads s"
                        + " JOIN forum.threads t ON t.id = s.thread_id"
                        + " WHERE t.status = 'VISIBLE' AND t.deleted_at IS NULL AND s.share_id IN ("
                        + String.join(", ", Collections.nCopies(shareIds.size(), "?")) + ")",
                rs -> {
                    found.put(
                            rs.getObject("share_id", UUID.class),
                            new ThreadRef(rs.getLong("number"), rs.getString("slug")));
                },
                args.toArray());
        return found;
    }
}
