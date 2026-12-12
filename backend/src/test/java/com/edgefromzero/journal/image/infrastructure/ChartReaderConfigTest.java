package com.edgefromzero.journal.image.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.edgefromzero.journal.image.application.StoredImage;
import com.edgefromzero.journal.image.domain.ChartReading;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Decision 20: {@code CHART_READER} chooses the reader; {@code tesseract} missing on the PATH turns the reader off. */
class ChartReaderConfigTest {

    @TempDir
    Path dir;

    @Test
    void select_noneOrEmpty_isTheReaderThatIsOff() {
        for (var value : new String[] {"none", " NONE ", "", null}) {
            var reader = ChartReaderConfig.select(value, "/usr/bin");
            assertThat(reader).isInstanceOf(NoChartImageReader.class);
            assertThat(reader.available()).isFalse();
        }
        var off = new NoChartImageReader();
        var image = new StoredImage(new ByteArrayInputStream(new byte[0]), "image/png", 0, List.of());
        assertThat(off.read(image)).isSameAs(ChartReading.EMPTY);
    }

    @Test
    void select_unknownValue_stopsTheStart() {
        assertThatThrownBy(() -> ChartReaderConfig.select("vision", "/usr/bin"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("tesseract");
    }

    @Test
    void select_tesseractMissingOnThePath_fallsBackToOff() {
        assertThat(ChartReaderConfig.select("tesseract", dir.toString())).isInstanceOf(NoChartImageReader.class);
        assertThat(ChartReaderConfig.select("tesseract", null)).isInstanceOf(NoChartImageReader.class);
    }

    @Test
    void select_tesseractOnThePath_isTheOcrReader() throws IOException {
        assumeTrue(dir.getFileSystem().supportedFileAttributeViews().contains("posix"), "no POSIX file modes");
        var bin = Files.createDirectory(dir.resolve("bin"));
        var executable = bin.resolve("tesseract");
        Files.writeString(executable, "#!/bin/sh\n");
        Files.setPosixFilePermissions(executable, PosixFilePermissions.fromString("rwx------"));
        var plain = Files.createDirectory(dir.resolve("plain"));
        Files.writeString(plain.resolve("tesseract"), "not executable");

        var path = String.join(File.pathSeparator, "", plain.toString(), bin.toString());
        var reader = ChartReaderConfig.select("Tesseract", path);

        assertThat(reader).isInstanceOf(TesseractChartImageReader.class);
        assertThat(reader.available()).isTrue();
        assertThat(ChartReaderConfig.findOnPath("tesseract", path)).contains(executable.toAbsolutePath());
    }
}
