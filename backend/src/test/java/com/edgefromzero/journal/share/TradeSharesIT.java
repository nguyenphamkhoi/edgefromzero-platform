package com.edgefromzero.journal.share;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.journal.JournalIntegrationTest;
import com.edgefromzero.journal.deletion.infrastructure.JournalAccountDeletion;
import com.edgefromzero.journal.facade.JournalDataExporter;
import com.edgefromzero.journal.facade.SharedTradeView;
import com.edgefromzero.journal.share.application.SharedTradeExport.ExportedShare;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

/**
 * JRN-15 slice A against PostgreSQL: the preview is the exact post and stores nothing, it holds no money, size, price or
 * account value; the share stores the projection (title, body, image keys) with its public re-encoded copies, the audit
 * entry and {@code journal.trade.shared} in one transaction; one SHARED share per Trade; the list, unshare (event,
 * audit, copies deleted), a re-share; every endpoint's validation, forbidden, another member's rows → 404 (also for an
 * Administrator), not found and conflicts; the Mute; the facade; the Trade deletion and the account deletion unsharing
 * first; the data export.
 */
class TradeSharesIT extends JournalIntegrationTest {

    private static final String TRADES = "/api/v1/journal/trades/";
    private static final String SHARES = "/api/v1/journal/shares";

    @Autowired
    private InProcessEvents events;

    @Autowired
    private JournalDataExporter exporter;

    @Autowired
    private SharedTradeView sharedTradeView;

    @Autowired
    private FileStorage storage;

    @Autowired
    private Clock clock;

    // --- fixtures

    private record Book(UUID account, UUID instrument, String accountName) {}

    private Book book(UUID owner) throws Exception {
        var name = "Broker account " + UUID.randomUUID().toString().substring(0, 6);
        var account = mapper.createObjectNode()
                .put("name", name)
                .put("platform", "MT5")
                .put("kind", "DEMO")
                .put("currency", "USD")
                .put("serverUtcOffsetMinutes", 0)
                .put("startingBalance", "12345");
        var accountId = id(read(
                send(post("/api/v1/journal/accounts"), member(owner), account).andExpect(status().isCreated())));
        var page = read(send(get("/api/v1/journal/instruments").param("size", "100"), member(owner), null)
                .andExpect(status().isOk()));
        for (var item : page.get("items")) {
            if (item.get("symbol").asText().equals("XAUUSD")) {
                return new Book(accountId, id(item), name);
            }
        }
        throw new AssertionError("No XAUUSD");
    }

    /** A Trade of {@code book}, closed when {@code closed}. */
    private UUID trade(UUID owner, Book book, boolean closed) throws Exception {
        var body = mapper.createObjectNode()
                .put("accountId", book.account().toString())
                .put("instrumentId", book.instrument().toString())
                .put("direction", "LONG")
                .put("status", closed ? "CLOSED" : "OPEN")
                .put("timeframe", "H1")
                .put("commission", "-3.21")
                .put("swap", "-1.17")
                .put("openedAt", "2026-12-01T08:00:00Z")
                .put("entryPrice", "2345.67")
                .put("size", "0.37")
                .put("initialSl", "2335.67")
                .put("initialTp", "2399.99");
        var exits = body.putArray("exits");
        body.putArray("tags").add("secret-tag");
        if (closed) {
            exits.addObject()
                    .put("exitedAt", "2026-12-01T09:00:00Z")
                    .put("price", "2355.67")
                    .put("size", "0.37");
        }
        return id(read(send(post("/api/v1/journal/trades"), member(owner), body).andExpect(status().isCreated())));
    }

    private UUID closedTrade(UUID owner) throws Exception {
        return trade(owner, book(owner), true);
    }

    private void plan(UUID owner, UUID trade, String thesis) throws Exception {
        var plan = mapper.createObjectNode()
                .put("thesis", thesis)
                .put("htfContext", "H4 uptrend")
                .put("rationale", "Private rationale, never shared")
                .put("invalidation", "A close below the sweep")
                .putNull("setupId");
        plan.putArray("confluences").add("Session open").add("Liquidity <sweep>");
        plan.putArray("emotionsBefore");
        plan.putArray("checklist");
        send(put(TRADES + trade + "/plan"), member(owner), plan).andExpect(status().isOk());
    }

    private void review(UUID owner, UUID trade) throws Exception {
        var body = mapper.createObjectNode()
                .put("planFollowed", "YES")
                .put("wentWell", "Waited for the close")
                .put("lesson", "Leave the stop\nwhere the plan put it");
        body.putArray("emotionsAfter");
        body.putArray("mistakes");
        send(put(TRADES + trade + "/review"), member(owner), body).andExpect(status().isOk());
    }

    private UUID image(UUID owner, UUID trade) throws Exception {
        var request = multipart(TRADES + trade + "/images")
                .file(new MockMultipartFile("file", "paste.png", "image/png", png()));
        request.param("stage", "AT_ENTRY");
        request.header("Authorization", member(owner));
        return id(read(mvc.perform(request).andExpect(status().isCreated())));
    }

    private UUID linkImage(UUID owner, UUID trade) throws Exception {
        var body = mapper.createObjectNode()
                .put("url", "https://www.tradingview.com/x/AbCdEfGh/")
                .put("stage", "REVIEW");
        return id(read(
                send(post(TRADES + trade + "/image-links"), member(owner), body).andExpect(status().isCreated())));
    }

    private ObjectNode request(List<String> fields, List<UUID> images) {
        var body = mapper.createObjectNode();
        var array = body.putArray("fields");
        fields.forEach(array::add);
        var ids = body.putArray("imageIds");
        images.forEach(id -> ids.add(id.toString()));
        return body;
    }

    private ResultActions preview(String token, UUID trade, ObjectNode body) throws Exception {
        return send(post(TRADES + trade + "/share-preview"), token, body);
    }

    private ResultActions share(String token, UUID trade, ObjectNode body) throws Exception {
        return send(post(TRADES + trade + "/shares"), token, body);
    }

    private ResultActions unshare(String token, UUID share) throws Exception {
        return send(post(SHARES + "/" + share + "/unshare"), token, null);
    }

    private static ResultActions code(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    private Map<String, Object> row(UUID share) {
        return jdbc.queryForMap(
                "SELECT trade_id, status, unshared_at, projection::text AS projection FROM journal.shared_trades"
                        + " WHERE id = ?",
                share);
    }

    private List<Map<String, Object>> outbox(UUID share) {
        return jdbc.queryForList(
                "SELECT event_type, payload::text AS payload FROM journal.outbox_events WHERE payload ->> 'shareId' = ?"
                        + " OR payload ->> 'targetId' = ? ORDER BY created_at, event_type",
                share.toString(),
                share.toString());
    }

    private int shareRows(UUID owner) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM journal.shared_trades WHERE user_id = ?", Integer.class, owner);
    }

    private boolean fileExists(String key) {
        try (var ignored = storage.open(StorageKey.parse(key, "journal"))) {
            return true;
        } catch (BusinessException | IOException missing) {
            return false;
        }
    }

    private static byte[] png() throws IOException {
        var out = new ByteArrayOutputStream();
        var image = new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, 0xFF8800);
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private void deleteAccount(UUID owner) {
        var payload = mapper.createObjectNode().put("userId", owner.toString());
        var event =
                new EventEnvelope(UUID.randomUUID(), "identity.user.deleted", 1, Instant.now(), "identity", payload);
        events.deliverTo(JournalAccountDeletion.NAME, event);
        events.deliverTo(JournalAccountDeletion.NAME, event);
    }

    // --- POST /trades/{id}/share-preview

    @Test
    void previewTradeShare_closedTrade_isTheExactPost_withoutMoneySizesPricesOrAccount_andStoresNothing()
            throws Exception {
        var book = book(ada);
        var trade = trade(ada, book, true);
        plan(ada, trade, "Line one\nLine <two> & \"three\"");
        review(ada, trade);
        var image = image(ada, trade);
        var stored = read(send(get(TRADES + trade), member(ada), null).andExpect(status().isOk()));

        var preview =
                read(preview(member(ada), trade, request(List.of("THESIS", "CONFLUENCES", "LESSON"), List.of(image)))
                        .andExpect(status().isOk()));

        assertThat(preview.get("title").asText()).isEqualTo("XAUUSD long · +1.00R");
        var html = preview.get("bodyHtml").asText();
        assertThat(html)
                .contains("XAUUSD", "Long", "H1", "2026-12-01", "+1.00R")
                .contains("<h3>Thesis</h3><p>Line one<br>Line &lt;two&gt; &amp; \"three\"</p>")
                .contains("<li>Liquidity &lt;sweep&gt;</li>")
                .contains("<p>Leave the stop<br>where the plan put it</p>")
                .doesNotContain("Waited for the close", "H4 uptrend", "Private rationale", "secret-tag", "<img")
                .doesNotContain(book.accountName(), "12345", "MT5", "DEMO", " USD");
        for (var field : List.of(
                "entryPrice",
                "size",
                "initialSl",
                "initialTp",
                "commission",
                "swap",
                "grossResult",
                "netResult",
                "initialRisk")) {
            var value = stored.get(field).asText();
            assertThat(value).as(field).isNotBlank();
            assertThat(html).as(field).doesNotContain(value);
        }
        assertThat(html).doesNotContain("2355.67", "0.37");
        assertThat(preview.get("images")).hasSize(1);
        assertThat(preview.at("/images/0/imageId").asText()).isEqualTo(image.toString());
        assertThat(preview.at("/images/0/stage").asText()).isEqualTo("AT_ENTRY");
        assertThat(shareRows(ada)).isZero();
    }

    @Test
    void previewTradeShare_brokenRequest_isValidationFailed() throws Exception {
        var trade = closedTrade(ada);
        var link = linkImage(ada, trade);
        var seven = new ArrayList<UUID>();
        for (var i = 0; i < 7; i++) {
            seven.add(UUID.randomUUID());
        }

        code(preview(member(ada), trade, request(List.of("NET_RESULT"), List.of())), 400, "VALIDATION_FAILED");
        code(preview(member(ada), trade, request(List.of("LESSON", "LESSON"), List.of())), 400, "VALIDATION_FAILED");
        code(preview(member(ada), trade, request(List.of(), seven)), 400, "VALIDATION_FAILED");
        code(preview(member(ada), trade, request(List.of(), List.of(link))), 400, "VALIDATION_FAILED");
        code(preview(member(ada), trade, mapper.createObjectNode()), 400, "VALIDATION_FAILED");
    }

    @Test
    void previewTradeShare_forbiddenNotFoundOrNotClosed_isRefused() throws Exception {
        var book = book(ada);
        var trade = trade(ada, book, true);
        var open = trade(ada, book, false);
        var bobs = closedTrade(bob);
        var bobsImage = image(bob, bobs);
        var empty = request(List.of(), List.of());

        preview(unverified(ada), trade, empty).andExpect(status().isForbidden());
        preview(null, trade, empty).andExpect(status().isUnauthorized());
        code(preview(member(ada), bobs, empty), 404, "TRADE_NOT_FOUND");
        code(preview(administrator(ada), bobs, empty), 404, "TRADE_NOT_FOUND");
        code(preview(member(ada), UUID.randomUUID(), empty), 404, "TRADE_NOT_FOUND");
        code(preview(member(ada), trade, request(List.of(), List.of(bobsImage))), 404, "IMAGE_NOT_FOUND");
        code(preview(member(ada), open, empty), 409, "TRADE_NOT_CLOSED");
    }

    // --- POST /trades/{id}/shares, GET /shares, POST /shares/{id}/unshare

    @Test
    void shareTrade_storesTheProjection_publicCopies_auditAndEvent_andTheCopyNeverChanges() throws Exception {
        var trade = closedTrade(ada);
        plan(ada, trade, "The thesis");
        var image = image(ada, trade);
        var body = request(List.of("THESIS"), List.of(image));
        var preview = read(preview(member(ada), trade, body).andExpect(status().isOk()));

        var created = read(share(member(ada), trade, body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SHARED"))
                .andExpect(jsonPath("$.tradeId").value(trade.toString()))
                .andExpect(jsonPath("$.title").value("XAUUSD long · +1.00R")));
        var shareId = id(created);

        var projection = mapper.readTree((String) row(shareId).get("projection"));
        var keys = new HashSet<String>();
        projection.fieldNames().forEachRemaining(keys::add);
        assertThat(keys).containsExactlyInAnyOrder("title", "bodyHtml", "imageKeys");
        var imageKey = projection.at("/imageKeys/0").asText();
        assertThat(imageKey).matches("public/journal/\\d{4}/[0-9a-f-]+\\.png");
        assertThat(fileExists(imageKey)).isTrue();
        var url = StorageKey.parse(imageKey, "journal").publicUrl();
        assertThat(projection.get("bodyHtml").asText())
                .isEqualTo(preview.get("bodyHtml").asText() + "<p><img src=\"" + url + "\" alt=\"At entry\"></p>");
        var privateKey =
                jdbc.queryForObject("SELECT file_key FROM journal.trade_images WHERE id = ?", String.class, image);
        assertThat(fileExists(privateKey)).isTrue();

        var written = outbox(shareId);
        assertThat(written)
                .extracting(e -> e.get("event_type"))
                .containsExactlyInAnyOrder("journal.trade.shared", "journal.audit.recorded");
        var event = written.stream()
                .filter(e -> e.get("event_type").equals("journal.trade.shared"))
                .findFirst()
                .orElseThrow();
        var payload = mapper.readTree((String) event.get("payload"));
        assertThat(payload.get("shareId").asText()).isEqualTo(shareId.toString());
        assertThat(payload.get("userId").asText()).isEqualTo(ada.toString());
        assertThat(payload.size()).isEqualTo(2);
        var audit = mapper.readTree((String) written.stream()
                .filter(e -> e.get("event_type").equals("journal.audit.recorded"))
                .findFirst()
                .orElseThrow()
                .get("payload"));
        assertThat(audit.get("action").asText()).isEqualTo("trade.shared");
        assertThat(audit.get("targetType").asText()).isEqualTo("shared-trade");
        assertThat(audit.get("actorId").asText()).isEqualTo(ada.toString());
        assertThat(audit.toString()).doesNotContain("The thesis");

        code(share(member(ada), trade, body), 409, "TRADE_ALREADY_SHARED");

        plan(ada, trade, "A changed thesis");
        assertThat(mapper.readTree((String) row(shareId).get("projection"))).isEqualTo(projection);

        var found = sharedTradeView.find(shareId).orElseThrow();
        assertThat(found.ownerId()).isEqualTo(ada);
        assertThat(found.title()).isEqualTo("XAUUSD long · +1.00R");
        assertThat(found.bodyHtml()).isEqualTo(projection.get("bodyHtml").asText());
        assertThat(found.shared()).isTrue();
        assertThat(sharedTradeView.find(UUID.randomUUID())).isEmpty();
        assertThat(sharedTradeView.find(null)).isEmpty();
    }

    @Test
    void sharedTradeView_returnsTheProjectionOnly() {
        assertThat(Arrays.stream(SharedTradeView.SharedTrade.class.getRecordComponents())
                        .map(component -> component.getName()))
                .containsExactly("shareId", "ownerId", "title", "bodyHtml", "status");
        assertThat(SharedTradeView.class.getDeclaredMethods())
                .extracting(method -> method.getName())
                .containsExactly("find");
    }

    @Test
    void unshareTrade_marksItUnshared_writesAuditAndEvent_deletesTheCopies_andAllowsANewShare() throws Exception {
        var trade = closedTrade(ada);
        var image = image(ada, trade);
        var body = request(List.of(), List.of(image));
        var shareId = id(read(share(member(ada), trade, body).andExpect(status().isCreated())));
        var imageKey = mapper.readTree((String) row(shareId).get("projection"))
                .at("/imageKeys/0")
                .asText();

        code(unshare(member(bob), shareId), 404, "SHARE_NOT_FOUND");
        code(unshare(administrator(bob), shareId), 404, "SHARE_NOT_FOUND");
        unshare(member(ada), shareId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNSHARED"))
                .andExpect(jsonPath("$.unsharedAt").isNotEmpty());

        assertThat(row(shareId).get("status")).isEqualTo("UNSHARED");
        assertThat(fileExists(imageKey)).isFalse();
        assertThat(outbox(shareId)).extracting(e -> e.get("event_type")).contains("journal.trade.unshared");
        assertThat(outbox(shareId).stream()
                        .map(e -> (String) e.get("payload"))
                        .filter(p -> p.contains("\"trade.unshared\"")))
                .hasSize(1);
        code(unshare(member(ada), shareId), 409, "SHARE_ALREADY_UNSHARED");
        code(unshare(member(ada), UUID.randomUUID()), 404, "SHARE_NOT_FOUND");
        unshare(unverified(ada), shareId).andExpect(status().isForbidden());

        var again = id(read(share(member(ada), trade, body).andExpect(status().isCreated())));
        assertThat(again).isNotEqualTo(shareId);
        assertThat(row(again).get("status")).isEqualTo("SHARED");
    }

    @Test
    void listMyShares_listsTheOwnersShares_newestFirst_andValidatesThePage() throws Exception {
        var book = book(ada);
        var first = trade(ada, book, true);
        var second = trade(ada, book, true);
        var empty = request(List.of(), List.of());
        var older = id(read(share(member(ada), first, empty).andExpect(status().isCreated())));
        var newer = id(read(share(member(ada), second, empty).andExpect(status().isCreated())));
        jdbc.update(
                "UPDATE journal.shared_trades SET shared_at = ? WHERE id = ?",
                Timestamp.from(clock.instant().minus(Duration.ofHours(1))),
                older);
        share(member(bob), closedTrade(bob), empty).andExpect(status().isCreated());

        var page = read(send(get(SHARES), member(ada), null).andExpect(status().isOk()));

        assertThat(page.get("total").asLong()).isEqualTo(2);
        assertThat(page.at("/items/0/id").asText()).isEqualTo(newer.toString());
        assertThat(page.at("/items/1/id").asText()).isEqualTo(older.toString());
        assertThat(page.at("/items/0/thread").isNull()).isTrue();
        var one = read(send(get(SHARES).param("size", "1").param("page", "1"), member(ada), null)
                .andExpect(status().isOk()));
        assertThat(one.get("items")).hasSize(1);
        code(send(get(SHARES).param("size", "0"), member(ada), null), 400, "VALIDATION_FAILED");
        code(send(get(SHARES).param("size", "101"), member(ada), null), 400, "VALIDATION_FAILED");
        code(send(get(SHARES).param("page", "-1"), member(ada), null), 400, "VALIDATION_FAILED");
        send(get(SHARES), unverified(ada), null).andExpect(status().isForbidden());
    }

    @Test
    void shareTrade_mutedMember_isForbidden_andNothingIsStored() throws Exception {
        var muted = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        var handle = "muted" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email, handle,"
                        + " display_name, status, email_verified_at, trust_level) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?,"
                        + " 'Muted', 'ACTIVE', ?, 0)",
                muted,
                now,
                now,
                handle + "@example.com",
                handle,
                now);
        jdbc.update(
                "INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, ?, ?)",
                muted,
                Role.MEMBER.name(),
                now);
        jdbc.update(
                "INSERT INTO identity.sanctions (id, created_at, updated_at, created_by, updated_by, user_id, kind,"
                        + " reason, until, issued_by) VALUES (?, ?, ?, 'it', 'it', ?, 'MUTE', 'Spam', ?, 'it')",
                UUID.randomUUID(),
                now,
                now,
                muted,
                Timestamp.from(clock.instant().plus(Duration.ofDays(1))));
        var trade = closedTrade(muted);

        code(share(member(muted), trade, request(List.of(), List.of())), 403, "MEMBER_MUTED");
        assertThat(shareRows(muted)).isZero();
        preview(member(muted), trade, request(List.of(), List.of())).andExpect(status().isOk());
    }

    @Test
    void shareTrade_notFoundOrNotClosed_isRefused() throws Exception {
        var book = book(ada);
        var empty = request(List.of(), List.of());
        code(share(member(ada), trade(ada, book, false), empty), 409, "TRADE_NOT_CLOSED");
        code(share(member(ada), closedTrade(bob), empty), 404, "TRADE_NOT_FOUND");
        code(share(member(ada), UUID.randomUUID(), empty), 404, "TRADE_NOT_FOUND");
        code(share(member(ada), trade(ada, book, true), request(List.of("X"), List.of())), 400, "VALIDATION_FAILED");
        share(unverified(ada), trade(ada, book, true), empty).andExpect(status().isForbidden());
    }

    // --- Trade deletion, account deletion, data export

    @Test
    void deleteTrade_unsharesItsShareFirst_andKeepsTheRowWithoutTheTrade() throws Exception {
        var trade = closedTrade(ada);
        var shareId =
                id(read(share(member(ada), trade, request(List.of(), List.of())).andExpect(status().isCreated())));

        send(delete(TRADES + trade), member(ada), null).andExpect(status().isNoContent());

        var row = row(shareId);
        assertThat(row.get("status")).isEqualTo("UNSHARED");
        assertThat(row.get("trade_id")).isNull();
        assertThat(outbox(shareId)).extracting(e -> e.get("event_type")).contains("journal.trade.unshared");
        var page = read(send(get(SHARES), member(ada), null).andExpect(status().isOk()));
        assertThat(page.at("/items/0/tradeId").isNull()).isTrue();
    }

    @SuppressWarnings("unchecked")
    @Test
    void exportAndAccountDeletion_coverTheShares_andTheDeletionUnsharesFirst() throws Exception {
        var trade = closedTrade(ada);
        var image = image(ada, trade);
        var shareId = id(read(
                share(member(ada), trade, request(List.of(), List.of(image))).andExpect(status().isCreated())));
        var imageKey = mapper.readTree((String) row(shareId).get("projection"))
                .at("/imageKeys/0")
                .asText();
        share(member(bob), closedTrade(bob), request(List.of(), List.of())).andExpect(status().isCreated());

        var data = (Map<String, Object>) exporter.export(ada).data();
        assertThat((List<ExportedShare>) data.get("shares")).singleElement().satisfies(share -> {
            assertThat(share.id()).isEqualTo(shareId);
            assertThat(share.tradeId()).isEqualTo(trade);
            assertThat(share.status()).isEqualTo("SHARED");
            assertThat(share.imageKeys()).containsExactly(imageKey);
            assertThat(share.title()).isEqualTo("XAUUSD long · +1.00R");
        });

        deleteAccount(ada);

        assertThat(shareRows(ada)).isZero();
        assertThat(shareRows(bob)).isPositive();
        assertThat(fileExists(imageKey)).isFalse();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.outbox_events WHERE event_type = 'journal.trade.unshared'"
                                + " AND payload ->> 'shareId' = ?",
                        Integer.class,
                        shareId.toString()))
                .isEqualTo(1);
        assertThatThrownBy(() -> storage.open(StorageKey.parse(imageKey, "journal")))
                .isInstanceOf(BusinessException.class);
    }
}
