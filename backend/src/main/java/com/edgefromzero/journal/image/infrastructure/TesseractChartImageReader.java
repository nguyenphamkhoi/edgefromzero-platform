package com.edgefromzero.journal.image.infrastructure;

import com.edgefromzero.journal.image.application.ChartImageReader;
import com.edgefromzero.journal.image.application.ChartReaderBusyException;
import com.edgefromzero.journal.image.application.StoredImage;
import com.edgefromzero.journal.image.domain.ChartReading;
import com.edgefromzero.journal.image.domain.ChartTextParser;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ProcessBuilder.Redirect;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The local OCR chart reader (ADR 0019): the image is decoded with the JDK, turned into a grayscale copy scaled up 2×
 * (less for a very large image) in a temporary PNG file, and read by {@code tesseract <file> stdout --psm 11} (sparse
 * text) through {@link ProcessBuilder}; the file is deleted afterwards. The command line holds only the executable found
 * at start and the temporary path the application built, never client input. One process at a time (a semaphore, to
 * protect the 2 vCPU, and one OCR thread), a caller waits at most 5 seconds for it, and a process running past 20
 * seconds is killed and answers an empty reading. {@link ChartTextParser} maps the text to fields; the text is never
 * logged.
 */
public final class TesseractChartImageReader implements ChartImageReader {

    private static final Logger log = LoggerFactory.getLogger(TesseractChartImageReader.class);

    static final Duration TIMEOUT = Duration.ofSeconds(20);
    static final Duration WAIT = Duration.ofSeconds(5);

    /** The grayscale copy holds at most this many pixels: a large screenshot is scaled up less than 2×. */
    static final long MAX_PIXELS = 25_000_000L;

    /** More output than this is cut: a chart's text is a few kilobytes. */
    private static final int MAX_OUTPUT_BYTES = 1024 * 1024;

    private final Path executable;
    private final Duration timeout;
    private final Duration wait;
    private final Semaphore slot = new Semaphore(1, true);

    TesseractChartImageReader(Path executable) {
        this(executable, TIMEOUT, WAIT);
    }

    TesseractChartImageReader(Path executable, Duration timeout, Duration wait) {
        this.executable = executable;
        this.timeout = timeout;
        this.wait = wait;
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public ChartReading read(StoredImage image) {
        acquire();
        try {
            return ChartTextParser.parse(recognise(image.content()), image.instrumentSymbols());
        } finally {
            slot.release();
        }
    }

    private void acquire() {
        try {
            if (!slot.tryAcquire(wait.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new ChartReaderBusyException();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ChartReaderBusyException();
        }
    }

    /** The OCR text of the image; empty when the image cannot be decoded or the engine fails or runs too long. */
    private String recognise(InputStream content) {
        Path file = null;
        try {
            var source = ImageIO.read(content);
            if (source == null) {
                log.warn("Chart reader: the stored image could not be decoded");
                return "";
            }
            file = Files.createTempFile("chart-", ".png");
            ImageIO.write(prepared(source), "png", file.toFile());
            return run(file);
        } catch (IOException e) {
            log.warn("Chart reader: OCR failed ({})", e.getClass().getSimpleName());
            return "";
        } finally {
            deleteQuietly(file);
        }
    }

    /** A grayscale copy scaled up 2× (bicubic), or less so that it stays within {@link #MAX_PIXELS}. */
    static BufferedImage prepared(BufferedImage source) {
        var pixels = (double) source.getWidth() * source.getHeight();
        var factor = Math.max(1.0, Math.min(2.0, Math.sqrt(MAX_PIXELS / pixels)));
        var width = (int) Math.round(source.getWidth() * factor);
        var height = (int) Math.round(source.getHeight() * factor);
        var gray = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        var graphics = gray.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return gray;
    }

    private String run(Path file) throws IOException {
        var builder = new ProcessBuilder(executable.toString(), file.toString(), "stdout", "--psm", "11")
                .redirectError(Redirect.DISCARD);
        builder.environment().put("OMP_THREAD_LIMIT", "1");
        var process = builder.start();
        process.getOutputStream().close();
        var output = new ByteArrayOutputStream();
        var pump = Thread.ofVirtual().start(() -> copy(process.getInputStream(), output));
        try {
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                process.waitFor(1, TimeUnit.SECONDS);
                log.warn("Chart reader: tesseract ran longer than {} seconds and was stopped", timeout.toSeconds());
                return "";
            }
            pump.join(Duration.ofSeconds(1));
            if (process.exitValue() != 0) {
                log.warn("Chart reader: tesseract exited with {}", process.exitValue());
                return "";
            }
            synchronized (output) {
                return output.toString(StandardCharsets.UTF_8);
            }
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            return "";
        }
    }

    private static void copy(InputStream from, OutputStream to) {
        var buffer = new byte[8192];
        var total = 0;
        try (from) {
            int read;
            while ((read = from.read(buffer)) != -1) {
                if (total < MAX_OUTPUT_BYTES) {
                    var kept = Math.min(read, MAX_OUTPUT_BYTES - total);
                    synchronized (to) {
                        to.write(buffer, 0, kept);
                    }
                    total += kept;
                }
            }
        } catch (IOException closed) {
            // the process was stopped; what was read so far is not used
        }
    }

    private static void deleteQuietly(Path file) {
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            log.warn("Chart reader: a temporary file could not be deleted");
        }
    }
}
