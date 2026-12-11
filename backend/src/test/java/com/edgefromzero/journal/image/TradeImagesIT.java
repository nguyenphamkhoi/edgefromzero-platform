package com.edgefromzero.journal.image;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.ImageLimits;
import com.edgefromzero.common.storage.ImageProcessor;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.journal.JournalIntegrationTest;
import com.edgefromzero.journal.deletion.infrastructure.JournalAccountDeletion;
import com.edgefromzero.journal.facade.JournalDataExporter;
import com.edgefromzero.journal.image.application.TradeImageExport.ExportedTradeImage;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

/**
 * JRN-06 against PostgreSQL: every endpoint's success, validation, forbidden or another member's row (404, also for an
 * Administrator), not found and conflict; EXIF stripped from the served bytes; the quota with two parallel uploads near
 * the limit; the 20 images per Trade; and the image rows, usage and files after a delete of the image or the Trade, the
 * account deletion and in the data export.
 */
class TradeImagesIT extends JournalIntegrationTest {

    private static final String QUOTA = (500L * 1024 * 1024) + "";
    private static final String LINK = "https://www.tradingview.com/x/AbC123/";

    @Autowired
    private FileStorage storage;

    @Autowired
    private ImageProcessor processor;

    @Autowired
    private InProcessEvents events;

    @Autowired
    private JournalDataExporter exporter;

    // --- set-up

    private UUID trade(UUID owner) throws Exception {
        var account = mapper.createObjectNode()
                .put("name", "Main " + UUID.randomUUID().toString().substring(0, 8))
                .put("platform", "MT5")
                .put("kind", "DEMO")
                .put("currency", "USD")
                .put("serverUtcOffsetMinutes", 0)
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

    private ResultActions upload(String token, UUID trade, byte[] bytes, String stage) throws Exception {
        var request = multipart("/api/v1/journal/trades/" + trade + "/images")
                .file(new MockMultipartFile("file", "paste.png", "image/png", bytes));
        if (stage != null) {
            request.param("stage", stage);
        }
        request.param("caption", "Entry");
        if (token != null) {
            request.header("Authorization", token);
        }
        return mvc.perform(request);
    }

    private JsonNode uploaded(UUID owner, UUID trade) throws Exception {
        return read(upload(member(owner), trade, png(40, 30), "AT_ENTRY").andExpect(status().isCreated()));
    }

    private ResultActions link(String token, UUID trade, String url) throws Exception {
        var body = mapper.createObjectNode().put("url", url).put("stage", "REVIEW");
        return send(post("/api/v1/journal/trades/" + trade + "/image-links"), token, body);
    }

    private long usage(UUID owner) {
        var bytes = jdbc.queryForList("SELECT bytes FROM journal.storage_usage WHERE user_id = ?", Long.class, owner);
        return bytes.isEmpty() ? 0 : bytes.getFirst();
    }

    private void setUsage(UUID owner, long bytes) {
        jdbc.update(
                "INSERT INTO journal.storage_usage (user_id, bytes, updated_at) VALUES (?, ?, ?)"
                        + " ON CONFLICT (user_id) DO UPDATE SET bytes = EXCLUDED.bytes",
                owner,
                bytes,
                Timestamp.from(Instant.now()));
    }

    private String keyOf(JsonNode image) {
        return jdbc.queryForObject("SELECT file_key FROM journal.trade_images WHERE id = ?", String.class, id(image));
    }

    private int imageRows(UUID owner) {
        return jdbc.queryForObject("SELECT count(*) FROM journal.trade_images WHERE user_id = ?", Integer.class, owner);
    }

    private static ResultActions code(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    // --- POST /trades/{id}/images

    @Test
    void uploadTradeImage_png_isCreated_storedPrivately_andCounted() throws Exception {
        var trade = trade(ada);

        var image = read(upload(member(ada), trade, png(40, 30), "AT_ENTRY")
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(jsonPath("$.kind").value("FILE"))
                .andExpect(jsonPath("$.stage").value("AT_ENTRY"))
                .andExpect(jsonPath("$.caption").value("Entry"))
                .andExpect(jsonPath("$.width").value(40))
                .andExpect(jsonPath("$.externalUrl").doesNotExist()));

        var key = keyOf(image);
        assertThat(key).matches("private/journal/\\d{4}/[0-9a-f-]+\\.png");
        assertThat(image.get("contentPath").asText()).isEqualTo("/api/v1/journal/images/" + id(image) + "/content");
        assertThat(storage.exists(new StorageKey(key))).isTrue();
        assertThat(usage(ada)).isEqualTo(image.get("bytes").asLong()).isPositive();
        send(get("/api/v1/journal/storage"), member(ada), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usedBytes").value(image.get("bytes").asLong()))
                .andExpect(jsonPath("$.quotaBytes").value(Long.parseLong(QUOTA)));
    }

    @Test
    void uploadTradeImage_jpegWithGpsExif_isServedWithoutIt() throws Exception {
        var trade = trade(ada);
        var original = insertAfterSoi(jpeg(40, 30), app1Exif());
        assertThat(new String(original, StandardCharsets.ISO_8859_1)).contains("GPSLatitude");

        var image = read(upload(member(ada), trade, original, "AT_EXIT").andExpect(status().isCreated()));
        var served = send(get("/api/v1/journal/images/" + id(image) + "/content"), member(ada), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/jpeg"))
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andReturn()
                .getResponse()
                .getContentAsByteArray();

        assertThat(keyOf(image)).endsWith(".jpg");
        assertThat(served).hasSize(image.get("bytes").asInt());
        assertThat(new String(served, StandardCharsets.ISO_8859_1)).doesNotContain("Exif", "GPS");
        assertThat(ImageIO.read(new ByteArrayInputStream(served)).getWidth()).isEqualTo(40);
    }

    @Test
    void uploadTradeImage_invalidStageOrImage_isRefused() throws Exception {
        var trade = trade(ada);

        code(upload(member(ada), trade, png(4, 4), "LATER"), 400, "VALIDATION_FAILED");
        upload(member(ada), trade, png(4, 4), null).andExpect(status().isBadRequest());
        code(
                upload(member(ada), trade, "GIF89a....".getBytes(StandardCharsets.US_ASCII), "AT_ENTRY"),
                400,
                "IMAGE_INVALID");
        assertThat(imageRows(ada)).isZero();
    }

    @Test
    void uploadTradeImage_withoutJournalUse_isForbidden_andAnotherMembersTrade_isNotFound() throws Exception {
        var trade = trade(ada);

        upload(unverified(ada), trade, png(4, 4), "AT_ENTRY").andExpect(status().isForbidden());
        code(upload(member(bob), trade, png(4, 4), "AT_ENTRY"), 404, "TRADE_NOT_FOUND");
        code(upload(administrator(bob), trade, png(4, 4), "AT_ENTRY"), 404, "TRADE_NOT_FOUND");
        code(upload(member(ada), UUID.randomUUID(), png(4, 4), "AT_ENTRY"), 404, "TRADE_NOT_FOUND");
        assertThat(imageRows(ada)).isZero();
        assertThat(imageRows(bob)).isZero();
    }

    @Test
    void uploadTradeImage_overTheQuota_isQuotaExceeded_andNothingIsStored() throws Exception {
        var trade = trade(ada);
        setUsage(ada, Long.parseLong(QUOTA) - 10);

        code(upload(member(ada), trade, png(40, 30), "AT_ENTRY"), 409, "QUOTA_EXCEEDED");

        assertThat(imageRows(ada)).isZero();
        assertThat(usage(ada)).isEqualTo(Long.parseLong(QUOTA) - 10);
    }

    @Test
    void uploadTradeImage_twoInParallelNearTheLimit_onlyOnePasses() throws Exception {
        // two Trades, so the Trade lock does not order them: only the conditional UPDATE of the usage does
        var trade = trade(ada);
        var other = trade(ada);
        var bytes = png(60, 40);
        var size = processor
                .process(new ByteArrayInputStream(bytes), ImageLimits.standard())
                .size();
        var start = Long.parseLong(QUOTA) - size - size / 2;
        setUsage(ada, start);

        List<Callable<Integer>> calls = List.of(
                () -> upload(member(ada), trade, bytes, "AT_ENTRY")
                        .andReturn()
                        .getResponse()
                        .getStatus(),
                () -> upload(member(ada), other, bytes, "AT_EXIT")
                        .andReturn()
                        .getResponse()
                        .getStatus());
        var statuses = concurrently(calls);

        assertThat(statuses).containsExactlyInAnyOrder(201, 409);
        assertThat(imageRows(ada)).isEqualTo(1);
        assertThat(usage(ada)).isEqualTo(start + size);
    }

    @Test
    void the21stImage_ofATrade_isTradeImageLimit() throws Exception {
        var trade = trade(ada);
        for (var i = 0; i < 20; i++) {
            link(member(ada), trade, LINK).andExpect(status().isCreated());
        }

        code(link(member(ada), trade, LINK), 409, "TRADE_IMAGE_LIMIT");
        code(upload(member(ada), trade, png(4, 4), "AT_ENTRY"), 409, "TRADE_IMAGE_LIMIT");
        assertThat(imageRows(ada)).isEqualTo(20);
        assertThat(usage(ada)).isZero();
    }

    // --- POST /trades/{id}/image-links

    @Test
    void addTradeImageLink_cases() throws Exception {
        var trade = trade(ada);

        link(member(ada), trade, LINK)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.kind").value("LINK"))
                .andExpect(jsonPath("$.externalUrl").value(LINK))
                .andExpect(jsonPath("$.contentPath").doesNotExist())
                .andExpect(jsonPath("$.bytes").value(0));
        code(link(member(ada), trade, "https://www.tradingview.com/chart/AbC123/"), 400, "TRADINGVIEW_LINK_INVALID");
        code(
                send(post("/api/v1/journal/trades/" + trade + "/image-links"), member(ada), mapper.createObjectNode()),
                400,
                "VALIDATION_FAILED");
        link(unverified(ada), trade, LINK).andExpect(status().isForbidden());
        code(link(member(bob), trade, LINK), 404, "TRADE_NOT_FOUND");
        code(link(administrator(bob), trade, LINK), 404, "TRADE_NOT_FOUND");
        assertThat(imageRows(ada)).isEqualTo(1);
    }

    // --- GET /trades/{id}/images, PUT /images/{id}

    @Test
    void listAndUpdateTradeImages_cases() throws Exception {
        var trade = trade(ada);
        var file = uploaded(ada, trade);
        var linkImage = read(link(member(ada), trade, LINK).andExpect(status().isCreated()));
        var update = mapper.createObjectNode().put("stage", "BEFORE_ENTRY").put("caption", "Setup forming");

        send(put("/api/v1/journal/images/" + id(linkImage)), member(ada), update)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stage").value("BEFORE_ENTRY"))
                .andExpect(jsonPath("$.caption").value("Setup forming"));
        send(get("/api/v1/journal/trades/" + trade + "/images"), member(ada), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(jsonPath("$[0].id").value(id(linkImage).toString()))
                .andExpect(jsonPath("$[1].id").value(id(file).toString()));

        code(
                send(put("/api/v1/journal/images/" + id(file)), member(ada), update.put("stage", "LATER")),
                400,
                "VALIDATION_FAILED");
        code(
                send(
                        put("/api/v1/journal/images/" + id(file)),
                        member(ada),
                        update.put("caption", "x".repeat(201)).put("stage", "REVIEW")),
                400,
                "VALIDATION_FAILED");
        send(put("/api/v1/journal/images/" + id(file)), unverified(ada), update).andExpect(status().isForbidden());
        var valid = mapper.createObjectNode().put("stage", "REVIEW");
        code(send(put("/api/v1/journal/images/" + id(file)), member(bob), valid), 404, "IMAGE_NOT_FOUND");
        code(send(put("/api/v1/journal/images/" + id(file)), administrator(bob), valid), 404, "IMAGE_NOT_FOUND");
        code(send(put("/api/v1/journal/images/" + UUID.randomUUID()), member(ada), valid), 404, "IMAGE_NOT_FOUND");
        code(send(get("/api/v1/journal/trades/" + trade + "/images"), member(bob), null), 404, "TRADE_NOT_FOUND");
        code(
                send(get("/api/v1/journal/trades/" + trade + "/images"), administrator(bob), null),
                404,
                "TRADE_NOT_FOUND");
        send(get("/api/v1/journal/trades/" + trade + "/images"), unverified(ada), null)
                .andExpect(status().isForbidden());
    }

    // --- GET /images/{id}/content

    @Test
    void getTradeImageContent_onlyTheOwnersFile() throws Exception {
        var trade = trade(ada);
        var file = uploaded(ada, trade);
        var linkImage = read(link(member(ada), trade, LINK).andExpect(status().isCreated()));
        var path = "/api/v1/journal/images/" + id(file) + "/content";

        send(get(path), member(ada), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/png"));
        code(send(get(path), member(bob), null), 404, "IMAGE_NOT_FOUND");
        code(send(get(path), administrator(bob), null), 404, "IMAGE_NOT_FOUND");
        send(get(path), unverified(ada), null).andExpect(status().isForbidden());
        send(get(path), null, null).andExpect(status().isUnauthorized());
        code(
                send(get("/api/v1/journal/images/" + id(linkImage) + "/content"), member(ada), null),
                404,
                "IMAGE_NOT_FOUND");
        code(
                send(get("/api/v1/journal/images/" + UUID.randomUUID() + "/content"), member(ada), null),
                404,
                "IMAGE_NOT_FOUND");
    }

    // --- DELETE /images/{id}, GET /storage

    @Test
    void deleteTradeImage_subtractsTheBytes_andRemovesTheFileAfterTheCommit() throws Exception {
        var trade = trade(ada);
        var kept = uploaded(ada, trade);
        var file = uploaded(ada, trade);
        var key = new StorageKey(keyOf(file));

        code(send(delete("/api/v1/journal/images/" + id(file)), member(bob), null), 404, "IMAGE_NOT_FOUND");
        code(send(delete("/api/v1/journal/images/" + id(file)), administrator(bob), null), 404, "IMAGE_NOT_FOUND");
        send(delete("/api/v1/journal/images/" + id(file)), unverified(ada), null)
                .andExpect(status().isForbidden());
        send(delete("/api/v1/journal/images/" + id(file)), member(ada), null).andExpect(status().isNoContent());

        assertThat(storage.exists(key)).isFalse();
        assertThat(usage(ada)).isEqualTo(kept.get("bytes").asLong());
        code(send(delete("/api/v1/journal/images/" + id(file)), member(ada), null), 404, "IMAGE_NOT_FOUND");
        send(get("/api/v1/journal/storage"), unverified(ada), null).andExpect(status().isForbidden());
        send(get("/api/v1/journal/storage"), member(bob), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usedBytes").value(0));
    }

    // --- the Trade's delete, the account deletion, the export

    @Test
    void deleteTrade_deletesItsImages_bytesAndFiles() throws Exception {
        var trade = trade(ada);
        var other = trade(ada);
        var file = uploaded(ada, trade);
        link(member(ada), trade, LINK).andExpect(status().isCreated());
        var kept = uploaded(ada, other);
        var key = new StorageKey(keyOf(file));

        send(delete("/api/v1/journal/trades/" + trade), member(ada), null).andExpect(status().isNoContent());

        assertThat(imageRows(ada)).isEqualTo(1);
        assertThat(storage.exists(key)).isFalse();
        assertThat(storage.exists(new StorageKey(keyOf(kept)))).isTrue();
        assertThat(usage(ada)).isEqualTo(kept.get("bytes").asLong());
    }

    @SuppressWarnings("unchecked")
    @Test
    void exportAndAccountDeletion_coverTheOwnersImages_filesDeletedAfterTheCommit() throws Exception {
        var file = uploaded(ada, trade(ada));
        var bobs = uploaded(bob, trade(bob));
        var key = new StorageKey(keyOf(file));

        var part = exporter.export(ada);
        var exported = (List<ExportedTradeImage>) ((Map<String, Object>) part.data()).get("images");
        assertThat(exported).singleElement().satisfies(image -> {
            assertThat(image.id()).isEqualTo(id(file));
            assertThat(image.fileKey()).isEqualTo(key.value());
            assertThat(image.caption()).isEqualTo("Entry");
        });
        assertThat(part.files()).isEmpty();

        var payload = mapper.createObjectNode().put("userId", ada.toString());
        events.deliverTo(
                JournalAccountDeletion.NAME,
                new EventEnvelope(UUID.randomUUID(), "identity.user.deleted", 1, Instant.now(), "identity", payload));

        assertThat(imageRows(ada)).isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.storage_usage WHERE user_id = ?", Integer.class, ada))
                .isZero();
        assertThat(storage.exists(key)).isFalse();
        assertThat(storage.exists(new StorageKey(keyOf(bobs)))).isTrue();
        assertThat(usage(bob)).isPositive();
    }

    // --- images

    private static byte[] png(int width, int height) throws IOException {
        var out = new ByteArrayOutputStream();
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, 0xFF8800);
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static byte[] jpeg(int width, int height) throws IOException {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "jpeg", out);
        return out.toByteArray();
    }

    private static byte[] app1Exif() {
        var payload = "Exif\0\0GPSLatitude 10.7769 GPSLongitude 106.7009".getBytes(StandardCharsets.ISO_8859_1);
        var segment = ByteBuffer.allocate(4 + payload.length);
        segment.put((byte) 0xFF)
                .put((byte) 0xE1)
                .putShort((short) (payload.length + 2))
                .put(payload);
        return segment.array();
    }

    private static byte[] insertAfterSoi(byte[] jpeg, byte[] segment) {
        var out = new ByteArrayOutputStream();
        out.write(jpeg, 0, 2);
        out.writeBytes(segment);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }
}
