package com.edgefromzero.journal.importing.application;

import com.edgefromzero.journal.importing.domain.ImportFormat;
import com.edgefromzero.journal.importing.domain.RowOutcome;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The Import batches part of the owner's data export, newest first, each with its report (decision 32). */
@Component
public class ImportBatchExport {

    /** One batch in {@code journal.json}; the account by id (exported beside it). */
    public record ExportedImportBatch(
            UUID id,
            UUID accountId,
            ImportFormat format,
            String fileName,
            long createdCount,
            long updatedCount,
            long refusedCount,
            List<ImportViews.ImportReportRowView> report,
            Instant createdAt,
            Instant undoneAt) {}

    private final ImportBatchStore store;

    public ImportBatchExport(ImportBatchStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true)
    public List<ExportedImportBatch> batchesOf(UUID userId) {
        return store.allOf(userId).stream()
                .map(batch -> new ExportedImportBatch(
                        batch.id(),
                        batch.accountId(),
                        batch.format(),
                        batch.fileName(),
                        batch.count(RowOutcome.CREATE),
                        batch.count(RowOutcome.UPDATE),
                        batch.count(RowOutcome.REFUSED),
                        batch.report().stream()
                                .map(ImportViews.ImportReportRowView::of)
                                .toList(),
                        batch.createdAt(),
                        batch.undoneAt()))
                .toList();
    }
}
