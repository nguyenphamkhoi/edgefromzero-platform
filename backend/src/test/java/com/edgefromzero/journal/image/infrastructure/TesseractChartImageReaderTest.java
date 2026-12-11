package com.edgefromzero.journal.image.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.edgefromzero.journal.image.application.ChartReaderBusyException;
import com.edgefromzero.journal.image.application.StoredImage;
import com.edgefromzero.journal.image.domain.ChartReading;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The process plumbing of the tesseract adapter, without tesseract: a shell script stands in for the engine, records its
 * arguments and the image it was given, and prints a fixed text, sleeps or fails. Skipped where there is no
 * {@code /bin/sh} or no POSIX file modes. The real engine is {@code TesseractChartImageReaderIT}.
 */
class TesseractChartImageReaderTest {

    private static final List<String> SYMBOLS = List.of("XAUUSD", "EURUSD");

    @TempDir
    Path dir;

    @BeforeEach
    void needsAShell() {
        assumeTrue(Files.isExecutable(Path.of("/bin/sh")), "no /bin/sh");
        assumeTrue(dir.getFileSystem().supportedFileAttributeViews().contains("posix"), "no POSIX file modes");
    }

    private Path engine(String body) throws IOException {
        var script = dir.resolve("fake-tesseract");
        Files.writeString(script, "#!/bin/sh\n" + body + "\n", StandardCharsets.UTF_8);
        Files.setPosixFilePermissions(script, PosixFilePermissions.fromString("rwx------"));
        return script;
    }

    private static StoredImage image(int width, int height) throws IOException {
        var out = new ByteArrayOutputStream();
        var picture = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        picture.setRGB(0, 0, 0xFF0000);
        ImageIO.write(picture, "png", out);
        var bytes = out.toByteArray();
        return new StoredImage(new ByteArrayInputStream(bytes), "image/png", bytes.length, SYMBOLS);
    }

    @Test
    void read_runsTheEngineOnAGrayscaleUpscaledCopy_andParsesItsText() throws IOException {
        var output = dir.resolve("output.txt");
        Files.writeString(output, "XAUUSD,H1\n\n#123456789 buy 0.10 2041.35\n\n#123456789 sl 2035.00\n");
        var engine = engine("printf '%s\\n' \"$@\" > '" + dir.resolve("args.txt") + "'\n"
                + "cp \"$1\" '" + dir.resolve("seen.png") + "'\n"
                + "cat '" + output + "'");

        var reading = new TesseractChartImageReader(engine).read(image(50, 20));

        var args = Files.readAllLines(dir.resolve("args.txt"));
        assertThat(args).hasSize(4);
        assertThat(args.subList(1, 4)).containsExactly("stdout", "--psm", "11");
        assertThat(Path.of(args.getFirst())).doesNotExist();
        var seen = ImageIO.read(dir.resolve("seen.png").toFile());
        assertThat(seen.getWidth()).isEqualTo(100);
        assertThat(seen.getHeight()).isEqualTo(40);
        assertThat(seen.getColorModel().getNumComponents()).isEqualTo(1);
        assertThat(reading.symbol().value()).isEqualTo("XAUUSD");
        assertThat(reading.direction().value()).isEqualTo("LONG");
        assertThat(reading.entry().value()).isEqualByComparingTo("2041.35");
        assertThat(reading.stopLoss().value()).isEqualByComparingTo("2035.00");
    }

    @Test
    void read_engineRunningTooLong_isStoppedAndAnswersNothing() throws IOException {
        var engine = engine("exec sleep 10");
        var reader = new TesseractChartImageReader(engine, Duration.ofMillis(300), Duration.ofSeconds(1));

        var started = System.nanoTime();
        var reading = reader.read(image(10, 10));

        assertThat(reading).isSameAs(ChartReading.EMPTY);
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(5));
    }

    @Test
    void read_engineFailing_answersNothing() throws IOException {
        var engine = engine("echo 'XAUUSD,H1'\nexit 3");

        assertThat(new TesseractChartImageReader(engine).read(image(10, 10))).isSameAs(ChartReading.EMPTY);
    }

    @Test
    void read_imageThatCannotBeDecoded_answersNothingWithoutRunningTheEngine() throws IOException {
        var marker = dir.resolve("ran");
        var engine = engine("touch '" + marker + "'");
        var bytes = "not an image".getBytes(StandardCharsets.UTF_8);

        var reading = new TesseractChartImageReader(engine)
                .read(new StoredImage(new ByteArrayInputStream(bytes), "image/png", bytes.length, SYMBOLS));

        assertThat(reading).isSameAs(ChartReading.EMPTY);
        assertThat(marker).doesNotExist();
    }

    @Test
    void read_secondCallerNotServedWithinTheWait_isBusy() throws Exception {
        var started = dir.resolve("started");
        var engine = engine("touch '" + started + "'\nexec sleep 2");
        var reader = new TesseractChartImageReader(engine, Duration.ofSeconds(5), Duration.ofMillis(200));

        var first = CompletableFuture.supplyAsync(() -> {
            try {
                return reader.read(image(10, 10));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        });
        var deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (!Files.exists(started) && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }
        assertThat(started).exists();

        assertThatThrownBy(() -> reader.read(image(10, 10))).isInstanceOf(ChartReaderBusyException.class);
        assertThat(first.get()).isSameAs(ChartReading.EMPTY);
    }

    @Test
    void prepared_largeImage_isNotScaledBeyondThePixelLimit() {
        var small = TesseractChartImageReader.prepared(new BufferedImage(30, 20, BufferedImage.TYPE_INT_RGB));
        assertThat(small.getWidth()).isEqualTo(60);
        assertThat(small.getType()).isEqualTo(BufferedImage.TYPE_BYTE_GRAY);

        var large = TesseractChartImageReader.prepared(new BufferedImage(5000, 4000, BufferedImage.TYPE_BYTE_GRAY));
        assertThat((long) large.getWidth() * large.getHeight())
                .isLessThanOrEqualTo(TesseractChartImageReader.MAX_PIXELS + 10_000);
        assertThat(large.getWidth()).isGreaterThanOrEqualTo(5000);
    }
}
