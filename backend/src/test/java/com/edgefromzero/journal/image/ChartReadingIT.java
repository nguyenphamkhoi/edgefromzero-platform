package com.edgefromzero.journal.image;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.journal.JournalIntegrationTest;
import com.edgefromzero.journal.image.application.ChartImageReader;
import com.edgefromzero.journal.image.application.ChartReaderBusyException;
import com.edgefromzero.journal.image.application.StoredImage;
import com.edgefromzero.journal.image.domain.ChartReading;
import com.edgefromzero.journal.image.domain.ReadField;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

/**
 * JRN-07 against PostgreSQL with a fake chart reader (the OCR engine is a boundary): the reader's status, a reading
 * (prices as decimal strings, the time with the account's server offset, empty fields left out, nothing stored), the
 * reader busy ({@code 429} with {@code Retry-After: 5}), unavailable, a TradingView link, another member's image
 * ({@code 404}, also for an Administrator), an unknown image and a malformed id.
 */
@Import(ChartReadingIT.FakeReaderConfig.class)
class ChartReadingIT extends JournalIntegrationTest {

    /** A switchable fake of the port: it records what it was given and answers the reading the test sets. */
    static class FakeReader implements ChartImageReader {
        final AtomicBoolean available = new AtomicBoolean(true);
        final AtomicBoolean busy = new AtomicBoolean();
        final AtomicReference<ChartReading> answer = new AtomicReference<>(ChartReading.EMPTY);
        final AtomicReference<StoredImage> seen = new AtomicReference<>();
        final AtomicReference<byte[]> seenBytes = new AtomicReference<>();

        @Override
        public boolean available() {
            return available.get();
        }

        @Override
        public ChartReading read(StoredImage image) {
            if (busy.get()) {
                throw new ChartReaderBusyException();
            }
            seen.set(image);
            try {
                seenBytes.set(image.content().readAllBytes());
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            return answer.get();
        }

        void reset() {
            available.set(true);
            busy.set(false);
            answer.set(ChartReading.EMPTY);
            seen.set(null);
            seenBytes.set(null);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FakeReaderConfig {
        @Bean
        @Primary
        FakeReader fakeChartImageReader() {
            return new FakeReader();
        }
    }

    @Autowired
    private FakeReader reader;

    @Autowired
    private FileStorage storage;

    @BeforeEach
    void resetReader() {
        reader.reset();
    }

    // --- set-up

    private UUID trade(UUID owner, int serverOffsetMinutes) throws Exception {
        var account = mapper.createObjectNode()
                .put("name", "Chart " + UUID.randomUUID().toString().substring(0, 8))
                .put("platform", "MT5")
                .put("kind", "DEMO")
                .put("currency", "USD")
                .put("serverUtcOffsetMinutes", serverOffsetMinutes)
                .put("startingBalance", "1000");
        var accountId = id(read(
                send(post("/api/v1/journal/accounts"), member(owner), account).andExpect(status().isCreated())));
        var instruments = read(send(get("/api/v1/journal/instruments").param("size", "100"), member(owner), null));
        String instrumentId = null;
        for (var item : instruments.get("items")) {
            if (item.get("symbol").asText().equals("XAUUSD")) {
                instrumentId = item.get("id").asText();
            }
        }
        ObjectNode body = mapper.createObjectNode()
                .put("accountId", accountId.toString())
                .put("instrumentId", instrumentId)
                .put("direction", "LONG")
                .put("status", "OPEN")
                .put("commission", "0")
                .put("swap", "0")
                .put("openedAt", "2026-12-01T08:00:00Z")
                .put("entryPrice", "2000.00")
                .put("size", "1");
        body.putArray("exits");
        body.putArray("tags");
        return id(read(send(post("/api/v1/journal/trades"), member(owner), body).andExpect(status().isCreated())));
    }

    private UUID image(UUID owner, UUID trade) throws Exception {
        var request = multipart("/api/v1/journal/trades/" + trade + "/images")
                .file(new MockMultipartFile("file", "chart.png", "image/png", png()))
                .param("stage", "AT_ENTRY")
                .header("Authorization", member(owner));
        return id(read(mvc.perform(request).andExpect(status().isCreated())));
    }

    private UUID link(UUID owner, UUID trade) throws Exception {
        var body = mapper.createObjectNode()
                .put("url", "https://www.tradingview.com/x/AbC123/")
                .put("stage", "AT_ENTRY");
        return id(read(send(post("/api/v1/journal/trades/" + trade + "/image-links"), member(owner), body)
                .andExpect(status().isCreated())));
    }

    private ResultActions reading(String token, Object imageId) throws Exception {
        return send(post("/api/v1/journal/images/" + imageId + "/reading"), token, null);
    }

    private static ResultActions code(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    private static byte[] png() throws IOException {
        var out = new ByteArrayOutputStream();
        var image = new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, 0x00AA44);
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    // --- GET /chart-reader

    @Test
    void getChartReaderStatus_answersWhetherTheServerReads() throws Exception {
        send(get("/api/v1/journal/chart-reader"), member(ada), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true));
        reader.available.set(false);
        send(get("/api/v1/journal/chart-reader"), member(ada), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false));
    }

    @Test
    void getChartReaderStatus_withoutJournalUse_isRefused() throws Exception {
        send(get("/api/v1/journal/chart-reader"), unverified(ada), null).andExpect(status().isForbidden());
        send(get("/api/v1/journal/chart-reader"), null, null).andExpect(status().isUnauthorized());
    }

    // --- POST /images/{id}/reading

    @Test
    void readTradeImage_file_answersTheFieldsAndStoresNothing() throws Exception {
        var trade = trade(ada, 120);
        var image = image(ada, trade);
        reader.answer.set(new ChartReading(
                new ReadField<>("XAUUSD", 0.9, "XAUUSD,H1"),
                new ReadField<>("H1", 0.9, "XAUUSD,H1"),
                new ReadField<>("LONG", 0.9, "#1 buy 0.10 2041.35"),
                new ReadField<>(new BigDecimal("2041.35"), 0.9, "#1 buy 0.10 2041.35"),
                new ReadField<>(new BigDecimal("2035.00"), 0.9, "sl 2035.00"),
                null,
                new ReadField<>(LocalDateTime.of(2026, 12, 1, 10, 15, 32), 0.8, "2026.12.01 10:15:32")));
        var before = jdbc.queryForMap("SELECT * FROM journal.trades WHERE id = ?", trade);

        reading(member(ada), image)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(jsonPath("$.fields.symbol.value").value("XAUUSD"))
                .andExpect(jsonPath("$.fields.symbol.confidence").value(0.9))
                .andExpect(jsonPath("$.fields.symbol.sourceText").value("XAUUSD,H1"))
                .andExpect(jsonPath("$.fields.timeframe.value").value("H1"))
                .andExpect(jsonPath("$.fields.direction.value").value("LONG"))
                .andExpect(jsonPath("$.fields.entry.value").value("2041.35"))
                .andExpect(jsonPath("$.fields.stopLoss.value").value("2035.00"))
                .andExpect(jsonPath("$.fields.takeProfit").doesNotExist())
                .andExpect(jsonPath("$.fields.time.value").value("2026-12-01T08:15:32Z"));

        var seen = reader.seen.get();
        assertThat(seen.contentType()).isEqualTo("image/png");
        assertThat(seen.instrumentSymbols()).contains("XAUUSD", "EURUSD");
        assertThat(ImageIO.read(new ByteArrayInputStream(reader.seenBytes.get()))
                        .getWidth())
                .isEqualTo(40);
        assertThat(jdbc.queryForMap("SELECT * FROM journal.trades WHERE id = ?", trade))
                .isEqualTo(before);
    }

    @Test
    void readTradeImage_nothingRead_answersNoFields() throws Exception {
        var image = image(ada, trade(ada, 0));

        reading(member(ada), image)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields").isEmpty());
    }

    @Test
    void readTradeImage_readerBusy_is429WithRetryAfter() throws Exception {
        var image = image(ada, trade(ada, 0));
        reader.busy.set(true);

        code(reading(member(ada), image), 429, "CHART_READER_BUSY").andExpect(header().string("Retry-After", "5"));
    }

    @Test
    void readTradeImage_readerOff_isUnavailable() throws Exception {
        var image = image(ada, trade(ada, 0));
        reader.available.set(false);

        code(reading(member(ada), image), 409, "CHART_READER_UNAVAILABLE");
        assertThat(reader.seen.get()).isNull();
    }

    @Test
    void readTradeImage_tradingViewLink_isNotReadable() throws Exception {
        var link = link(ada, trade(ada, 0));

        code(reading(member(ada), link), 409, "IMAGE_NOT_READABLE");
        assertThat(reader.seen.get()).isNull();
    }

    @Test
    void readTradeImage_anotherMembersImage_isNotFound_alsoForAnAdministrator() throws Exception {
        var image = image(ada, trade(ada, 0));

        code(reading(member(bob), image), 404, "IMAGE_NOT_FOUND");
        code(reading(administrator(bob), image), 404, "IMAGE_NOT_FOUND");
        reader.available.set(false);
        code(reading(member(bob), image), 404, "IMAGE_NOT_FOUND");
        assertThat(reader.seen.get()).isNull();
    }

    @Test
    void readTradeImage_unknownOrMalformedId_isRefused() throws Exception {
        code(reading(member(ada), UUID.randomUUID()), 404, "IMAGE_NOT_FOUND");
        reading(member(ada), "not-a-uuid").andExpect(status().isBadRequest());
        reading(unverified(ada), UUID.randomUUID()).andExpect(status().isForbidden());
        reading(null, UUID.randomUUID()).andExpect(status().isUnauthorized());
    }

    @Test
    void readTradeImage_fileGoneFromStorage_isNotFound() throws Exception {
        var image = image(ada, trade(ada, 0));
        var key = jdbc.queryForObject("SELECT file_key FROM journal.trade_images WHERE id = ?", String.class, image);
        storage.delete(new StorageKey(key));

        code(reading(member(ada), image), 404, "IMAGE_NOT_FOUND");
        assertThat(reader.seen.get()).isNull();
    }
}
