package com.edgefromzero.admin.dashboard.application;

import com.edgefromzero.admin.dashboard.domain.StatusLine;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Reads the status lines the backup job and the restore test write (ADM-03, Phase 2 decision 32), on every call: the
 * first line of {@code platform.admin.backup-status-file} and {@code platform.admin.restore-status-file}, mounted read
 * only. A file that is absent or cannot be read is {@code unknown}, never an error.
 */
@Component
public class StatusFiles {

    /** The most characters read from a line; a longer line is cut (the detail keeps at most 200 anyway). */
    static final int LINE_MAX = 1024;

    private final Path backupFile;
    private final Path restoreFile;

    public StatusFiles(
            @Value("${platform.admin.backup-status-file:/status/backup-status}") String backupFile,
            @Value("${platform.admin.restore-status-file:/status/restore-status}") String restoreFile) {
        this.backupFile = Path.of(backupFile);
        this.restoreFile = Path.of(restoreFile);
    }

    public StatusLine backup() {
        return StatusLine.parse(firstLine(backupFile), "backup");
    }

    public StatusLine restoreTest() {
        return StatusLine.parse(firstLine(restoreFile), "restore");
    }

    static String firstLine(Path file) {
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            var buffer = new char[LINE_MAX];
            var read = reader.read(buffer, 0, LINE_MAX);
            if (read <= 0) {
                return null;
            }
            var text = new String(buffer, 0, read);
            var end = text.indexOf('\n');
            return end < 0 ? text : text.substring(0, end);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
