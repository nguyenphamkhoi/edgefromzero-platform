package com.edgefromzero.journal.image.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.edgefromzero.journal.image.application.StoredImage;
import java.awt.Color;
import java.awt.Font;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/**
 * The real engine on a rendered MT5-like screenshot. Runs only where {@code tesseract} is on the PATH (the app image, a
 * developer machine with it installed); skipped elsewhere (WAITING_ON_USER W3).
 */
class TesseractChartImageReaderIT {

    @Test
    void read_renderedTradeWindow_readsSymbolSideAndPrices() throws IOException {
        var executable = ChartReaderConfig.findOnPath("tesseract", System.getenv("PATH"));
        assumeTrue(executable.isPresent(), "tesseract is not installed");

        var bytes = screenshot(
                "XAUUSD,H1", "#123456789 buy 0.10 2041.35", "#123456789 sl 2035.00", "#123456789 tp 2055.00");
        var reading = new TesseractChartImageReader(executable.get())
                .read(new StoredImage(
                        new ByteArrayInputStream(bytes), "image/png", bytes.length, List.of("XAUUSD", "EURUSD")));

        assertThat(reading.symbol().value()).isEqualTo("XAUUSD");
        assertThat(reading.timeframe().value()).isEqualTo("H1");
        assertThat(reading.direction().value()).isEqualTo("LONG");
        assertThat(reading.entry().value()).isEqualByComparingTo("2041.35");
        assertThat(reading.stopLoss().value()).isEqualByComparingTo("2035.00");
        assertThat(reading.takeProfit().value()).isEqualByComparingTo("2055.00");
    }

    /** Dark text on a light background, one label per line, as a chart's labels look. */
    private static byte[] screenshot(String... lines) throws IOException {
        var image = new BufferedImage(900, 80 * lines.length + 40, BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
            graphics.setColor(Color.BLACK);
            graphics.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 32));
            for (var i = 0; i < lines.length; i++) {
                graphics.drawString(lines[i], 30, 60 + 80 * i);
            }
        } finally {
            graphics.dispose();
        }
        var out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }
}
