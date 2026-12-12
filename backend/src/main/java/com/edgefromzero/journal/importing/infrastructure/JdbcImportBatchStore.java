package com.edgefromzero.journal.importing.infrastructure;

import com.edgefromzero.journal.importing.application.ImportBatchStore;
import com.edgefromzero.journal.importing.application.ImportViews.ImportBatchView;
import com.edgefromzero.journal.importing.domain.ImportBatch;
import com.edgefromzero.journal.importing.domain.ImportFormat;
import com.edgefromzero.journal.importing.domain.ReportLine;
import com.edgefromzero.journal.importing.domain.RowOutcome;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Repository;

@Repository
class JdbcImportBatchStore implements ImportBatchStore {

    private static final String COLUMNS =
            "b.id, b.user_id, b.account_id, b.format, b.file_name, b.report::text AS report,"
                    + " b.created_at, b.undone_at";
    private static final String VIEW_COLUMNS = "b.id, b.account_id, a.name AS account_name, b.format, b.file_name,"
            + " b.created_count, b.updated_count, b.refused_count, b.created_at, b.undone_at";
    private static final String VIEW_FROM = " FROM journal.import_batches b"
            + " JOIN journal.trading_accounts a ON a.id = b.account_id AND a.user_id = b.user_id";
    private static final TypeReference<List<StoredLine>> LINES = new TypeReference<>() {};

    /** One row of the stored report as JSON. */
    record StoredLine(
            int line,
            @Nullable String positionId,
            RowOutcome outcome,
            @Nullable String reason) {}

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    JdbcImportBatchStore(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Override
    public String lockLoginHash(UUID userId, UUID accountId) {
        return hash(" FOR UPDATE", userId, accountId);
    }

    @Override
    public String loginHash(UUID userId, UUID accountId) {
        return hash("", userId, accountId);
    }

    private String hash(String lock, UUID userId, UUID accountId) {
        return jdbc
                .queryForList(
                        "SELECT login_number_hash FROM journal.trading_accounts WHERE user_id = ? AND id = ?" + lock,
                        String.class,
                        userId,
                        accountId)
                .stream()
                .filter(value -> value != null)
                .findFirst()
                .orElse(null);
    }

    @Override
    public void storeLoginHash(UUID userId, UUID accountId, String hash) {
        jdbc.update(
                "UPDATE journal.trading_accounts SET login_number_hash = ? WHERE user_id = ? AND id = ?"
                        + " AND login_number_hash IS NULL",
                hash,
                userId,
                accountId);
    }

    @Override
    public void insert(ImportBatch batch, String actor) {
        var created = Timestamp.from(batch.createdAt());
        jdbc.update(
                "INSERT INTO journal.import_batches (id, created_at, updated_at, created_by, updated_by, user_id,"
                        + " account_id, format, file_name, created_count, updated_count, refused_count, report,"
                        + " undone_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?)",
                batch.id(),
                created,
                created,
                actor,
                actor,
                batch.userId(),
                batch.accountId(),
                batch.format().name(),
                batch.fileName(),
                (int) batch.count(RowOutcome.CREATE),
                (int) batch.count(RowOutcome.UPDATE),
                (int) batch.count(RowOutcome.REFUSED),
                json(batch.report()),
                batch.undoneAt() == null ? null : Timestamp.from(batch.undoneAt()));
    }

    @Override
    public Optional<ImportBatch> findOwned(UUID userId, UUID id) {
        return find("", userId, id);
    }

    @Override
    public Optional<ImportBatch> findOwnedForUpdate(UUID userId, UUID id) {
        return find(" FOR UPDATE", userId, id);
    }

    private Optional<ImportBatch> find(String lock, UUID userId, UUID id) {
        return jdbc
                .query(
                        "SELECT " + COLUMNS + " FROM journal.import_batches b WHERE b.user_id = ? AND b.id = ?" + lock,
                        (rs, row) -> batch(rs),
                        userId,
                        id)
                .stream()
                .findFirst();
    }

    @Override
    public void markUndone(ImportBatch batch, String actor) {
        jdbc.update(
                "UPDATE journal.import_batches SET undone_at = ?, updated_at = ?, updated_by = ?"
                        + " WHERE user_id = ? AND id = ?",
                Timestamp.from(batch.undoneAt()),
                Timestamp.from(batch.undoneAt()),
                actor,
                batch.userId(),
                batch.id());
    }

    @Override
    public Optional<ImportBatchView> viewOf(UUID userId, UUID id) {
        return jdbc
                .query(
                        "SELECT " + VIEW_COLUMNS + VIEW_FROM + " WHERE b.user_id = ? AND b.id = ?",
                        (rs, row) -> view(rs),
                        userId,
                        id)
                .stream()
                .findFirst();
    }

    @Override
    public List<ImportBatchView> page(UUID userId, UUID accountId, int page, int size) {
        var args = new ArrayList<Object>(List.of(userId));
        var where = " WHERE b.user_id = ?";
        if (accountId != null) {
            where += " AND b.account_id = ?";
            args.add(accountId);
        }
        args.add(size);
        args.add((long) page * size);
        return jdbc.query(
                "SELECT " + VIEW_COLUMNS + VIEW_FROM + where + " ORDER BY b.created_at DESC, b.id LIMIT ? OFFSET ?",
                (rs, row) -> view(rs),
                args.toArray());
    }

    @Override
    public long count(UUID userId, UUID accountId) {
        Long count = accountId == null
                ? jdbc.queryForObject(
                        "SELECT count(*) FROM journal.import_batches WHERE user_id = ?", Long.class, userId)
                : jdbc.queryForObject(
                        "SELECT count(*) FROM journal.import_batches WHERE user_id = ? AND account_id = ?",
                        Long.class,
                        userId,
                        accountId);
        return count == null ? 0 : count;
    }

    @Override
    public List<ImportBatch> allOf(UUID userId) {
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM journal.import_batches b WHERE b.user_id = ? ORDER BY b.created_at DESC,"
                        + " b.id",
                (rs, row) -> batch(rs),
                userId);
    }

    @Override
    public int deleteAllOf(UUID userId) {
        return jdbc.update("DELETE FROM journal.import_batches WHERE user_id = ?", userId);
    }

    private ImportBatch batch(ResultSet rs) throws SQLException {
        var undone = rs.getTimestamp("undone_at");
        return new ImportBatch(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getObject("account_id", UUID.class),
                ImportFormat.valueOf(rs.getString("format")),
                rs.getString("file_name"),
                lines(rs.getString("report")),
                rs.getTimestamp("created_at").toInstant(),
                undone == null ? null : undone.toInstant());
    }

    private static ImportBatchView view(ResultSet rs) throws SQLException {
        var undone = rs.getTimestamp("undone_at");
        return new ImportBatchView(
                rs.getObject("id", UUID.class),
                rs.getObject("account_id", UUID.class),
                rs.getString("account_name"),
                ImportFormat.valueOf(rs.getString("format")),
                rs.getString("file_name"),
                rs.getInt("created_count"),
                rs.getInt("updated_count"),
                rs.getInt("refused_count"),
                rs.getTimestamp("created_at").toInstant(),
                undone == null ? null : undone.toInstant());
    }

    private String json(List<ReportLine> report) {
        var stored = report.stream()
                .map(line -> new StoredLine(line.line(), line.positionId(), line.outcome(), line.reason()))
                .toList();
        try {
            return objectMapper.writeValueAsString(stored);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("An import report could not be written as JSON", e);
        }
    }

    private List<ReportLine> lines(String json) {
        try {
            return objectMapper.readValue(json, LINES).stream()
                    .map(line -> new ReportLine(line.line(), line.positionId(), line.outcome(), line.reason()))
                    .toList();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unreadable report of a stored import batch", e);
        }
    }
}
