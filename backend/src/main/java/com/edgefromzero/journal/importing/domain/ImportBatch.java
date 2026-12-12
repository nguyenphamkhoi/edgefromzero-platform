package com.edgefromzero.journal.importing.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One real Import of a report into a Trading account (JRN-03): the counts and per-row report, kept for the owner's list.
 * It can be undone once (decision 15): {@link #undo} marks it, the Trades it created are deleted with it, and the batch
 * stays listed as undone.
 */
public final class ImportBatch {

    public static final int FILE_NAME_MAX = 200;

    private final UUID id;
    private final UUID userId;
    private final UUID accountId;
    private final ImportFormat format;
    private final String fileName;
    private final List<ReportLine> report;
    private final Instant createdAt;
    private Instant undoneAt;

    public ImportBatch(
            UUID id,
            UUID userId,
            UUID accountId,
            ImportFormat format,
            String fileName,
            List<ReportLine> report,
            Instant createdAt,
            Instant undoneAt) {
        this.id = id;
        this.userId = userId;
        this.accountId = accountId;
        this.format = format;
        this.fileName = fileName;
        this.report = List.copyOf(report);
        this.createdAt = createdAt;
        this.undoneAt = undoneAt;
    }

    /**
     * The name the upload carried, as plain text: the part after the last {@code /} or {@code \}, without control
     * characters, at most 200 characters; {@code report} when nothing is left.
     */
    public static String fileName(String raw) {
        var name = raw == null ? "" : raw;
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        name = name.codePoints()
                .filter(c -> !Character.isISOControl(c))
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                .toString()
                .strip();
        if (name.codePointCount(0, name.length()) > FILE_NAME_MAX) {
            name = name.substring(0, name.offsetByCodePoints(0, FILE_NAME_MAX)).strip();
        }
        return name.isEmpty() ? "report" : name;
    }

    /** Marks the batch undone; a second undo is an {@link ImportAlreadyUndoneException}. */
    public void undo(Instant now) {
        if (undoneAt != null) {
            throw new ImportAlreadyUndoneException();
        }
        undoneAt = now;
    }

    public long count(RowOutcome outcome) {
        return report.stream().filter(line -> line.outcome() == outcome).count();
    }

    public UUID id() {
        return id;
    }

    public UUID userId() {
        return userId;
    }

    public UUID accountId() {
        return accountId;
    }

    public ImportFormat format() {
        return format;
    }

    public String fileName() {
        return fileName;
    }

    public List<ReportLine> report() {
        return report;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant undoneAt() {
        return undoneAt;
    }
}
