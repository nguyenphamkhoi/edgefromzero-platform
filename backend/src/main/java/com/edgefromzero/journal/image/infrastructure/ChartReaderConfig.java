package com.edgefromzero.journal.image.infrastructure;

import com.edgefromzero.journal.image.application.ChartImageReader;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Chooses the chart reader (Phase 3 plan decision 20, ADR 0019): {@code platform.journal.chart-reader}
 * ({@code CHART_READER}) is {@code none} (the default, local machines) or {@code tesseract} (production, the image
 * installs it). {@code tesseract} chosen but not found on the {@code PATH} falls back to {@link NoChartImageReader} with
 * one warning at start; any other value stops the start.
 */
@Configuration(proxyBeanMethods = false)
class ChartReaderConfig {

    private static final Logger log = LoggerFactory.getLogger(ChartReaderConfig.class);

    static final String TESSERACT = "tesseract";
    static final String NONE = "none";

    @Bean
    ChartImageReader chartImageReader(@Value("${platform.journal.chart-reader:none}") String reader) {
        return select(reader, System.getenv("PATH"));
    }

    /** The reader for {@code value}, looking for the executable in the directories of {@code path}. */
    static ChartImageReader select(String value, String path) {
        var choice = value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
        if (choice.isEmpty() || choice.equals(NONE)) {
            return new NoChartImageReader();
        }
        if (!choice.equals(TESSERACT)) {
            throw new IllegalStateException(
                    "platform.journal.chart-reader must be 'tesseract' or 'none', not '" + value + "'");
        }
        var executable = findOnPath(TESSERACT, path);
        if (executable.isEmpty()) {
            log.warn("CHART_READER=tesseract but tesseract is not on the PATH: the chart reader is off");
            return new NoChartImageReader();
        }
        log.info("Chart reader: tesseract");
        return new TesseractChartImageReader(executable.get());
    }

    /** The first executable file named {@code name} in the directories of {@code path}. */
    static Optional<Path> findOnPath(String name, String path) {
        if (path == null || path.isBlank()) {
            return Optional.empty();
        }
        for (var directory : path.split(File.pathSeparator)) {
            if (directory.isBlank()) {
                continue;
            }
            try {
                var candidate = Path.of(directory, name);
                if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
                    return Optional.of(candidate.toAbsolutePath());
                }
            } catch (InvalidPathException ignored) {
                // a malformed PATH entry is skipped
            }
        }
        return Optional.empty();
    }
}
