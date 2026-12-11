package com.edgefromzero.journal.importing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ImportBatchTest {

    private static final Instant NOW = Instant.parse("2026-12-11T09:00:00Z");

    private static ImportBatch batch() {
        return new ImportBatch(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                ImportFormat.CSV,
                "report.csv",
                List.of(
                        new ReportLine(2, "1", RowOutcome.CREATE, null),
                        new ReportLine(3, "2", RowOutcome.CREATE, null),
                        new ReportLine(4, null, RowOutcome.REFUSED, "The row has no position id.")),
                NOW,
                null);
    }

    @Test
    void undo_once_marksIt_twiceIsRefused() {
        var batch = batch();

        batch.undo(NOW);

        assertThat(batch.undoneAt()).isEqualTo(NOW);
        assertThatThrownBy(() -> batch.undo(NOW)).isInstanceOf(ImportAlreadyUndoneException.class);
    }

    @Test
    void count_countsEachOutcome() {
        var batch = batch();

        assertThat(batch.count(RowOutcome.CREATE)).isEqualTo(2);
        assertThat(batch.count(RowOutcome.UPDATE)).isZero();
        assertThat(batch.count(RowOutcome.REFUSED)).isEqualTo(1);
    }

    @Test
    void fileName_keepsTheLastPartAsPlainTextOfAtMost200Characters() {
        assertThat(ImportBatch.fileName("C:\\Users\\me\\ReportHistory-1.html")).isEqualTo("ReportHistory-1.html");
        assertThat(ImportBatch.fileName("../a/b.csv")).isEqualTo("b.csv");
        assertThat(ImportBatch.fileName("re\u0000port\n.csv")).isEqualTo("report.csv");
        assertThat(ImportBatch.fileName(null)).isEqualTo("report");
        assertThat(ImportBatch.fileName("  ")).isEqualTo("report");
        assertThat(ImportBatch.fileName("x".repeat(250))).hasSize(200);
    }

    @Test
    void loginHash_isTheSha256HexOfTheNumber() {
        assertThat(LoginHash.of("51234567"))
                .hasSize(64)
                .matches("[0-9a-f]{64}")
                .isEqualTo(LoginHash.of(" 51234567 "))
                .isNotEqualTo(LoginHash.of("51234568"));
    }
}
