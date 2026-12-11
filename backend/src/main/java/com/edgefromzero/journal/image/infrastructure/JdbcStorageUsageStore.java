package com.edgefromzero.journal.image.infrastructure;

import com.edgefromzero.journal.JournalModuleConfig;
import com.edgefromzero.journal.image.application.StorageUsageStore;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * {@code journal.storage_usage} (decision 19): the quota is kept by one conditional {@code UPDATE}, which locks the row,
 * so a parallel upload waits for the first one's commit and is then measured against the new total.
 */
@Repository
class JdbcStorageUsageStore implements StorageUsageStore {

    private final JdbcTemplate jdbc;

    JdbcStorageUsageStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean add(UUID userId, long bytes, long limit, Instant at) {
        var now = Timestamp.from(at);
        jdbc.update(
                "INSERT INTO journal.storage_usage (user_id, bytes, updated_at) VALUES (?, 0, ?)"
                        + " ON CONFLICT (user_id) DO NOTHING",
                userId,
                now);
        return jdbc.update(
                        "UPDATE journal.storage_usage SET bytes = bytes + ?, updated_at = ?"
                                + " WHERE user_id = ? AND bytes + ? <= ?",
                        bytes,
                        now,
                        userId,
                        bytes,
                        limit)
                == 1;
    }

    @Override
    public void subtract(UUID userId, long bytes, Instant at) {
        jdbc.update(
                "UPDATE journal.storage_usage SET bytes = GREATEST(bytes - ?, 0), updated_at = ? WHERE user_id = ?",
                bytes,
                Timestamp.from(at),
                userId);
    }

    @Override
    public void deleteOf(UUID userId) {
        jdbc.update("DELETE FROM journal.storage_usage WHERE user_id = ?", userId);
    }

    /** The bytes the member's journal image files take; 0 before the first upload or for another module's name. */
    @Override
    public long used(UUID userId, String module) {
        if (!JournalModuleConfig.SCHEMA.equals(module)) {
            return 0;
        }
        var bytes = jdbc.queryForList("SELECT bytes FROM journal.storage_usage WHERE user_id = ?", Long.class, userId);
        return bytes.isEmpty() ? 0 : bytes.get(0);
    }
}
