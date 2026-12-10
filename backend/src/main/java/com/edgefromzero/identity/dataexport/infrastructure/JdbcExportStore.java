package com.edgefromzero.identity.dataexport.infrastructure;

import com.edgefromzero.identity.dataexport.application.ExportStore;
import com.edgefromzero.identity.dataexport.domain.DataExport;
import com.edgefromzero.identity.dataexport.domain.ExportStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcExportStore implements ExportStore {

    private static final String COLUMNS = "id, user_id, status, file_key, created_at, ready_at, expires_at";

    private final JdbcTemplate jdbc;

    JdbcExportStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean lockLiveAccount(UUID userId) {
        return !jdbc.queryForList(
                        "SELECT id FROM identity.users WHERE id = ? AND status <> 'DELETED' FOR UPDATE", userId)
                .isEmpty();
    }

    @Override
    public Optional<Instant> lastCountedRequestAt(UUID userId) {
        var last = jdbc.queryForObject(
                "SELECT max(created_at) FROM identity.data_exports WHERE user_id = ? AND status <> 'FAILED'",
                Timestamp.class,
                userId);
        return Optional.ofNullable(last).map(Timestamp::toInstant);
    }

    @Override
    public void insertRequested(UUID id, UUID userId, Instant now) {
        var at = Timestamp.from(now);
        jdbc.update(
                "INSERT INTO identity.data_exports (id, created_at, updated_at, created_by, updated_by, user_id, status)"
                        + " VALUES (?, ?, ?, ?, ?, ?, 'REQUESTED')",
                id,
                at,
                at,
                userId.toString(),
                userId.toString(),
                userId);
    }

    @Override
    public List<DataExport> newest(UUID userId, int limit) {
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM identity.data_exports WHERE user_id = ? ORDER BY created_at DESC, id DESC"
                        + " LIMIT ?",
                JdbcExportStore::row,
                userId,
                limit);
    }

    @Override
    public Optional<Claimed> claimNextRequested() {
        return jdbc
                .query(
                        "SELECT id, user_id FROM identity.data_exports WHERE status = 'REQUESTED'"
                                + " ORDER BY created_at, id LIMIT 1",
                        (rs, n) -> new Claimed(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class)))
                .stream()
                .findFirst();
    }

    @Override
    public Optional<Recipient> findRecipient(UUID userId) {
        return jdbc
                .query(
                        "SELECT email, display_name, handle FROM identity.users WHERE id = ? AND status <> 'DELETED'",
                        (rs, n) -> new Recipient(
                                rs.getString("email"), rs.getString("display_name"), rs.getString("handle")),
                        userId)
                .stream()
                .findFirst();
    }

    @Override
    public boolean markReady(UUID id, String fileKey, Instant readyAt, Instant expiresAt) {
        return jdbc.update(
                        "UPDATE identity.data_exports SET status = 'READY', file_key = ?, ready_at = ?, expires_at = ?,"
                                + " updated_at = ?, updated_by = 'system' WHERE id = ? AND status = 'REQUESTED'",
                        fileKey,
                        Timestamp.from(readyAt),
                        Timestamp.from(expiresAt),
                        Timestamp.from(readyAt),
                        id)
                == 1;
    }

    @Override
    public void markFailed(UUID id, Instant now) {
        jdbc.update(
                "UPDATE identity.data_exports SET status = 'FAILED', updated_at = ?, updated_by = 'system'"
                        + " WHERE id = ? AND status = 'REQUESTED'",
                Timestamp.from(now),
                id);
    }

    @Override
    public Optional<Grant> consumeDownloadToken(String tokenHash, Instant now) {
        return jdbc
                .query(
                        "UPDATE identity.one_time_tokens SET used_at = ? WHERE token_hash = ?"
                                + " AND purpose = 'EXPORT_DOWNLOAD' AND used_at IS NULL AND expires_at > ?"
                                + " RETURNING user_id, data->>'exportId' AS export_id",
                        (rs, n) -> grant(rs),
                        Timestamp.from(now),
                        tokenHash,
                        Timestamp.from(now))
                .stream()
                .flatMap(Optional::stream)
                .findFirst();
    }

    @Override
    public Optional<DataExport> findReady(UUID exportId, UUID userId, Instant now) {
        return jdbc
                .query(
                        "SELECT " + COLUMNS + " FROM identity.data_exports WHERE id = ? AND user_id = ?"
                                + " AND status = 'READY' AND expires_at > ? FOR UPDATE",
                        JdbcExportStore::row,
                        exportId,
                        userId,
                        Timestamp.from(now))
                .stream()
                .findFirst();
    }

    @Override
    public void expireNow(UUID exportId, Instant now) {
        jdbc.update(
                "UPDATE identity.data_exports SET status = 'EXPIRED', expires_at = ?, updated_at = ?,"
                        + " updated_by = 'system' WHERE id = ? AND status = 'READY'",
                Timestamp.from(now),
                Timestamp.from(now),
                exportId);
    }

    @Override
    public boolean markDownloadFailed(UUID exportId, Instant now) {
        return jdbc.update(
                        "UPDATE identity.data_exports SET status = 'FAILED', updated_at = ?, updated_by = 'system'"
                                + " WHERE id = ? AND status = 'EXPIRED' AND file_key IS NOT NULL",
                        Timestamp.from(now),
                        exportId)
                == 1;
    }

    @Override
    public int expireDue(Instant now) {
        return jdbc.update(
                "UPDATE identity.data_exports SET status = 'EXPIRED', updated_at = ?, updated_by = 'system'"
                        + " WHERE status = 'READY' AND expires_at <= ?",
                Timestamp.from(now),
                Timestamp.from(now));
    }

    @Override
    public List<DataExport> withFilesToDelete(int limit, Instant expiredBy) {
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM identity.data_exports WHERE status IN ('EXPIRED', 'FAILED')"
                        + " AND file_key IS NOT NULL AND expires_at <= ? ORDER BY created_at LIMIT ?",
                JdbcExportStore::row,
                Timestamp.from(expiredBy),
                limit);
    }

    @Override
    public void clearFileKey(UUID exportId, Instant now) {
        jdbc.update(
                "UPDATE identity.data_exports SET file_key = NULL, updated_at = ?, updated_by = 'system' WHERE id = ?",
                Timestamp.from(now),
                exportId);
    }

    private static Optional<Grant> grant(ResultSet rs) throws SQLException {
        var exportId = rs.getString("export_id");
        if (exportId == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(new Grant(rs.getObject("user_id", UUID.class), UUID.fromString(exportId)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static DataExport row(ResultSet rs, int n) throws SQLException {
        return new DataExport(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                ExportStatus.valueOf(rs.getString("status")),
                rs.getString("file_key"),
                instant(rs, "created_at"),
                instant(rs, "ready_at"),
                instant(rs, "expires_at"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        var value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
