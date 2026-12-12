package com.edgefromzero.admin.dashboard.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.admin.dashboard.domain.StatusLine;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StatusFilesTest {

    @TempDir
    private Path dir;

    private StatusFiles files() {
        return new StatusFiles(
                dir.resolve("backup-status").toString(),
                dir.resolve("restore-status").toString());
    }

    @Test
    void backupAndRestoreTest_filesWithStatusLines_readTheFirstLineOfEach() throws IOException {
        Files.writeString(
                dir.resolve("backup-status"),
                "2026-12-11T03:00:07Z backup ok daily/2026-12-11 db=12M\n2026-12-10T03:00:00Z backup failed old\n");
        Files.writeString(dir.resolve("restore-status"), "2026-12-07T05:10:00Z restore failed counts differ");

        assertThat(files().backup())
                .isEqualTo(new StatusLine("ok", Instant.parse("2026-12-11T03:00:07Z"), "daily/2026-12-11 db=12M"));
        assertThat(files().restoreTest())
                .isEqualTo(new StatusLine("failed", Instant.parse("2026-12-07T05:10:00Z"), "counts differ"));
    }

    @Test
    void backup_fileAbsent_isUnknown() {
        assertThat(files().backup()).isEqualTo(StatusLine.UNKNOWN_LINE);
        assertThat(files().restoreTest()).isEqualTo(StatusLine.UNKNOWN_LINE);
    }

    @Test
    void backup_emptyFile_isUnknown() throws IOException {
        Files.writeString(dir.resolve("backup-status"), "");

        assertThat(files().backup()).isEqualTo(StatusLine.UNKNOWN_LINE);
    }

    @Test
    void backup_directoryInPlaceOfTheFile_isUnknown() throws IOException {
        Files.createDirectory(dir.resolve("backup-status"));

        assertThat(files().backup()).isEqualTo(StatusLine.UNKNOWN_LINE);
    }

    @Test
    void backup_fileRewritten_isReadAgainOnEveryCall() throws IOException {
        var statusFiles = files();
        Files.writeString(dir.resolve("backup-status"), "2026-12-10T03:00:00Z backup failed disk full\n");
        assertThat(statusFiles.backup().status()).isEqualTo("failed");

        Files.writeString(dir.resolve("backup-status"), "2026-12-11T03:00:00Z backup ok daily/2026-12-11\n");

        assertThat(statusFiles.backup().status()).isEqualTo("ok");
    }

    @Test
    void backup_hugeLineWithoutNewline_isCutAndStillParsed() throws IOException {
        Files.writeString(dir.resolve("backup-status"), "2026-12-11T03:00:07Z backup ok " + "x".repeat(10_000));

        var line = files().backup();

        assertThat(line.status()).isEqualTo("ok");
        assertThat(line.detail()).hasSize(StatusLine.DETAIL_MAX);
    }
}
