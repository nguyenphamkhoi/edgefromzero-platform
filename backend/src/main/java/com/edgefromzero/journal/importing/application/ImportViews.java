package com.edgefromzero.journal.importing.application;

import com.edgefromzero.journal.importing.domain.ImportFormat;
import com.edgefromzero.journal.importing.domain.ReportLine;
import com.edgefromzero.journal.importing.domain.RowOutcome;
import com.edgefromzero.journal.trade.domain.Direction;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** The answers of the import endpoints (JRN-03 §2). */
public final class ImportViews {

    private ImportViews() {}

    /** One Import batch as the owner's list shows it. */
    public record ImportBatchView(
            UUID id,
            UUID accountId,
            String accountName,
            ImportFormat format,
            String fileName,
            int createdCount,
            int updatedCount,
            int refusedCount,
            Instant createdAt,
            @Nullable Instant undoneAt) {}

    /** One page of the owner's batches, newest first. */
    public record ImportBatchPage(List<ImportBatchView> items, int page, int size, long total) {}

    /** How many rows each outcome has. */
    public record ImportCounts(int created, int updated, int refused) {}

    /**
     * One row of a dry run or an import: what was read (null where the row could not be read) and its outcome; the
     * times are UTC, converted from server time with the account's offset; the volume a decimal string.
     */
    public record ImportRowView(
            int line,
            @Nullable String positionId,
            @Nullable String symbol,
            @Nullable Direction direction,
            @Nullable Instant openedAt,
            @Nullable Instant closedAt,
            @Nullable String volume,
            RowOutcome outcome,
            @Nullable String reason) {}

    /**
     * A dry run ({@code batch} null, nothing written) or an import (the batch written). {@code loginMatches} is null
     * when the report has no login or the account none stored yet; the login itself is never returned.
     */
    public record ImportResult(
            ImportFormat format,
            String fileName,
            int serverUtcOffsetMinutes,
            @Nullable Boolean loginMatches,
            ImportCounts counts,
            List<ImportRowView> rows,
            @Nullable ImportBatchView batch) {}

    /** One row of a batch's stored report. */
    public record ImportReportRowView(
            int line,
            @Nullable String positionId,
            RowOutcome outcome,
            @Nullable String reason) {

        static ImportReportRowView of(ReportLine line) {
            return new ImportReportRowView(line.line(), line.positionId(), line.outcome(), line.reason());
        }
    }

    /** A batch with its stored report and how many of the Trades it created now hold a plan, a review or images. */
    public record ImportDetail(ImportBatchView batch, List<ImportReportRowView> rows, int createdTradesWithNotes) {}

    /** The number of Trades an undo deleted. */
    public record UndoResult(int deletedTrades) {}
}
