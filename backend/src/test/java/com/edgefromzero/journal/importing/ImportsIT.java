package com.edgefromzero.journal.importing;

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
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.journal.JournalIntegrationTest;
import com.edgefromzero.journal.deletion.infrastructure.JournalAccountDeletion;
import com.edgefromzero.journal.facade.JournalDataExporter;
import com.edgefromzero.journal.importing.application.ImportBatchExport.ExportedImportBatch;
import com.edgefromzero.journal.importing.domain.LoginHash;
import com.fasterxml.jackson.databind.JsonNode;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

/**
 * JRN-03 against PostgreSQL with the hand-made MT5 HTML and CSV fixtures: dry run and import, duplicates by position id,
 * the login check, unknown symbols and missing headers, the list, the detail and undo, the owner checks (also for an
 * Administrator), two imports at once, the undo's images and its count of Trades with notes, the data export and the
 * account deletion.
 */
class ImportsIT extends JournalIntegrationTest {

    private static final String LOGIN = "51234567";

    @Autowired
    private InProcessEvents events;

    @Autowired
    private JournalDataExporter exporter;

    @Autowired
    private FileStorage storage;

    private static byte[] fixture(String name) {
        try (var in = Objects.requireNonNull(ImportsIT.class.getResourceAsStream("/journal/import/" + name), name)) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] html() {
        return fixture("mt5-report.html");
    }

    private static byte[] htmlOfLogin(String login) {
        return new String(html(), StandardCharsets.UTF_8).replace(LOGIN, login).getBytes(StandardCharsets.UTF_8);
    }

    private UUID account(UUID owner, String name) throws Exception {
        var body = mapper.createObjectNode()
                .put("name", name)
                .put("platform", "MT5")
                .put("kind", "DEMO")
                .put("currency", "USD")
                .put("serverUtcOffsetMinutes", 120)
                .put("startingBalance", "1000");
        return id(
                read(send(post("/api/v1/journal/accounts"), member(owner), body).andExpect(status().isCreated())));
    }

    private ResultActions upload(UUID account, String token, byte[] content, String dryRun, String confirm)
            throws Exception {
        var request = multipart("/api/v1/journal/accounts/" + account + "/imports");
        if (content != null) {
            request.file(new MockMultipartFile("file", "ReportHistory-" + suffix + ".html", "text/html", content));
        }
        if (dryRun != null) {
            request.param("dryRun", dryRun);
        }
        if (confirm != null) {
            request.param("confirmAccount", confirm);
        }
        return send(request, token, null);
    }

    private JsonNode imported(UUID account, UUID owner, byte[] content) throws Exception {
        return read(upload(account, member(owner), content, "false", null).andExpect(status().isCreated()));
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    /** A CSV of closed XAUUSD positions with the given ids. */
    private static byte[] positions(String... ids) {
        var csv = new StringBuilder("Position ID;Open Time;Symbol;Type;Volume;Open Price;Stop Loss;Take Profit;"
                + "Close Time;Close Price;Commission;Swap;Profit\n");
        for (var positionId : ids) {
            csv.append(positionId)
                    .append(";2026.12.01 10:00;XAUUSD;buy;0.10;2000.00;;;2026.12.01 11:00;2005.00;0;0;50\n");
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    private UUID position(UUID account, String positionId) {
        return jdbc.queryForObject(
                "SELECT id FROM journal.trades WHERE account_id = ? AND external_position_id = ?",
                UUID.class,
                account,
                positionId);
    }

    private JsonNode image(UUID trade) throws Exception {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB), "png", out);
        var request = multipart("/api/v1/journal/trades/" + trade + "/images")
                .file(new MockMultipartFile("file", "paste.png", "image/png", out.toByteArray()))
                .param("stage", "AT_ENTRY");
        return read(send(request, member(ada), null).andExpect(status().isCreated()));
    }

    private String imageKey(JsonNode image) {
        return jdbc.queryForObject("SELECT file_key FROM journal.trade_images WHERE id = ?", String.class, id(image));
    }

    private void writePlan(UUID trade) throws Exception {
        var plan = mapper.createObjectNode().put("thesis", "Retest of the break");
        plan.putNull("setupId");
        plan.putArray("confluences");
        plan.putArray("emotionsBefore");
        plan.putArray("checklist");
        send(put("/api/v1/journal/trades/" + trade + "/plan"), member(ada), plan)
                .andExpect(status().isOk());
    }

    private long usage(UUID owner) {
        var bytes = jdbc.queryForList("SELECT bytes FROM journal.storage_usage WHERE user_id = ?", Long.class, owner);
        return bytes.isEmpty() ? 0 : bytes.getFirst();
    }

    private static List<String> outcomes(JsonNode result) {
        var outcomes = new ArrayList<String>();
        result.get("rows")
                .forEach(row -> outcomes.add(row.get("positionId").asText() + ":"
                        + row.get("outcome").asText()));
        return outcomes;
    }

    private static ResultActions problem(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    // --- POST /api/v1/journal/accounts/{id}/imports

    @Test
    void dryRun_answersEveryRow_writesNothing() throws Exception {
        var account = account(ada, "Main " + suffix);

        var result = read(upload(account, member(ada), html(), null, null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store")));

        assertThat(result.get("format").asText()).isEqualTo("MT5_HTML");
        assertThat(result.get("fileName").asText()).isEqualTo("ReportHistory-" + suffix + ".html");
        assertThat(result.get("serverUtcOffsetMinutes").asInt()).isEqualTo(120);
        assertThat(result.get("loginMatches").isNull()).isTrue();
        assertThat(result.get("batch").isNull()).isTrue();
        assertThat(result.path("counts").get("created").asInt()).isEqualTo(3);
        assertThat(result.path("counts").get("refused").asInt()).isEqualTo(3);
        assertThat(outcomes(result))
                .containsExactly(
                        "1001:CREATE", "1002:CREATE", "1003:REFUSED", "1004:REFUSED", "1005:CREATE", "1006:REFUSED");
        var first = result.get("rows").get(0);
        assertThat(first.get("openedAt").asText()).isEqualTo("2026-12-01T08:00:00Z");
        assertThat(first.get("closedAt").asText()).isEqualTo("2026-12-01T10:30:00Z");
        assertThat(first.get("direction").asText()).isEqualTo("LONG");
        assertThat(first.get("volume").asText()).isEqualTo("0.1");
        assertThat(result.get("rows").get(2).get("reason").asText()).contains("Unknown instrument \"GER40\"");
        assertThat(result.toString()).doesNotContain(LOGIN);
        assertThat(count("SELECT count(*) FROM journal.trades WHERE user_id = ?", ada))
                .isZero();
        assertThat(count("SELECT count(*) FROM journal.import_batches WHERE user_id = ?", ada))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT login_number_hash FROM journal.trading_accounts WHERE id = ?", String.class, account))
                .isNull();
    }

    @Test
    void import_html_createsTheClosedTradesAndTheBatch_storesTheLoginHash() throws Exception {
        var account = account(ada, "Main " + suffix);

        var result = imported(account, ada, html());

        var batch = result.get("batch");
        assertThat(batch.get("createdCount").asInt()).isEqualTo(3);
        assertThat(batch.get("updatedCount").asInt()).isZero();
        assertThat(batch.get("refusedCount").asInt()).isEqualTo(3);
        assertThat(batch.get("accountName").asText()).isEqualTo("Main " + suffix);
        assertThat(batch.get("undoneAt").isNull()).isTrue();
        var batchId = UUID.fromString(batch.get("id").asText());
        var trade = jdbc.queryForMap(
                "SELECT * FROM journal.trades WHERE user_id = ? AND account_id = ? AND external_position_id = '1001'",
                ada,
                account);
        assertThat(trade.get("source")).isEqualTo("IMPORT");
        assertThat(trade.get("status")).isEqualTo("CLOSED");
        assertThat(trade.get("import_batch_id")).isEqualTo(batchId);
        assertThat(((java.sql.Timestamp) trade.get("opened_at")).toInstant())
                .isEqualTo(Instant.parse("2026-12-01T08:00:00Z"));
        assertThat(trade.get("initial_sl")).isNull();
        assertThat(trade.get("final_sl").toString()).isEqualTo("1990.00000000");
        assertThat(trade.get("commission").toString()).isEqualTo("-0.7000");
        assertThat(trade.get("net_result").toString()).isEqualTo("99.3000");
        assertThat(trade.get("r_multiple")).isNull();
        assertThat(count(
                        "SELECT count(*) FROM journal.trade_exits WHERE user_id = ? AND trade_id = ? AND result = 100"
                                + " AND result_entered",
                        ada,
                        trade.get("id")))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT net_result FROM journal.trades WHERE user_id = ? AND external_position_id = '1005'",
                        String.class,
                        ada))
                .isEqualTo("1193.0000");
        assertThat(jdbc.queryForObject(
                        "SELECT login_number_hash FROM journal.trading_accounts WHERE id = ?", String.class, account))
                .isEqualTo(LoginHash.of(LOGIN));
        var report = jdbc.queryForObject(
                "SELECT report::text FROM journal.import_batches WHERE id = ?", String.class, batchId);
        assertThat(report).contains("Unknown instrument").doesNotContain(LOGIN);
    }

    @Test
    void import_csv_readsTheAliasesAndRefusesTheBadRow() throws Exception {
        var account = account(ada, "Main " + suffix);

        var result = imported(account, ada, fixture("positions.csv"));

        assertThat(result.get("format").asText()).isEqualTo("CSV");
        assertThat(outcomes(result)).containsExactly("2001:CREATE", "2002:CREATE", "2003:REFUSED");
        assertThat(result.get("rows").get(2).get("line").asInt()).isEqualTo(5);
        assertThat(result.get("loginMatches").isNull()).isTrue();
        assertThat(jdbc.queryForObject(
                        "SELECT login_number_hash FROM journal.trading_accounts WHERE id = ?", String.class, account))
                .isNull();
    }

    @Test
    void import_samePositionsAgain_updatesTheExecutionOnly_keepsTheOwnersFields() throws Exception {
        var account = account(ada, "Main " + suffix);
        var first = imported(account, ada, html());
        var tradeId = jdbc.queryForObject(
                "SELECT id FROM journal.trades WHERE user_id = ? AND account_id = ? AND external_position_id = '1001'",
                UUID.class,
                ada,
                account);
        jdbc.update(
                "UPDATE journal.trades SET initial_sl = 1995, planned_entry = 1999.5, timeframe = 'H1' WHERE id = ?",
                tradeId);
        jdbc.update(
                "INSERT INTO journal.trade_tags (trade_id, tag, user_id, created_at) VALUES (?, 'kept', ?, now())",
                tradeId,
                ada);
        var changed = new String(html(), StandardCharsets.UTF_8)
                .replace("<td>2010.00</td><td>-0.70</td>", "<td>2012.00</td><td>-1.00</td>")
                .getBytes(StandardCharsets.UTF_8);

        var again = imported(account, ada, changed);

        assertThat(again.get("batch").get("createdCount").asInt()).isZero();
        assertThat(again.get("batch").get("updatedCount").asInt()).isEqualTo(3);
        assertThat(count("SELECT count(*) FROM journal.trades WHERE user_id = ? AND account_id = ?", ada, account))
                .isEqualTo(3);
        var trade = jdbc.queryForMap("SELECT * FROM journal.trades WHERE id = ?", tradeId);
        assertThat(trade.get("initial_sl").toString()).isEqualTo("1995.00000000");
        assertThat(trade.get("planned_entry").toString()).isEqualTo("1999.50000000");
        assertThat(trade.get("timeframe")).isEqualTo("H1");
        assertThat(trade.get("commission").toString()).isEqualTo("-1.0000");
        assertThat(trade.get("r_multiple").toString()).isEqualTo("2.4000");
        assertThat(trade.get("import_batch_id"))
                .isEqualTo(UUID.fromString(first.get("batch").get("id").asText()));
        assertThat(count("SELECT count(*) FROM journal.trade_tags WHERE trade_id = ? AND tag = 'kept'", tradeId))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM journal.trade_exits WHERE trade_id = ? AND price = 2012", tradeId))
                .isEqualTo(1);
    }

    @Test
    void import_reportOfAnotherLogin_isAMismatchUnlessConfirmed_theStoredHashStays() throws Exception {
        var account = account(ada, "Main " + suffix);
        imported(account, ada, html());
        var other = htmlOfLogin("98765432");

        var dry = read(upload(account, member(ada), other, "true", null).andExpect(status().isOk()));
        assertThat(dry.get("loginMatches").asBoolean()).isFalse();
        assertThat(read(upload(account, member(ada), html(), "true", null))
                        .get("loginMatches")
                        .asBoolean())
                .isTrue();
        problem(upload(account, member(ada), other, "false", null), 409, "IMPORT_ACCOUNT_MISMATCH");

        var confirmed =
                read(upload(account, member(ada), other, "false", "true").andExpect(status().isCreated()));

        assertThat(confirmed.get("batch").get("updatedCount").asInt()).isEqualTo(3);
        assertThat(jdbc.queryForObject(
                        "SELECT login_number_hash FROM journal.trading_accounts WHERE id = ?", String.class, account))
                .isEqualTo(LoginHash.of(LOGIN));
    }

    @Test
    void import_refusals_validationFileAndLayout() throws Exception {
        var account = account(ada, "Main " + suffix);

        problem(upload(account, member(ada), null, "true", null), 400, "VALIDATION_FAILED");
        problem(
                upload(account, member(ada), new byte[5 * 1024 * 1024 + 1], "true", null),
                400,
                "IMPORT_FILE_TOO_LARGE");
        problem(
                upload(account, member(ada), "no table here".getBytes(StandardCharsets.UTF_8), "true", null),
                400,
                "IMPORT_FORMAT_UNKNOWN");
        var missing = "Time;Position;Symbol;Type;Volume;Price;S / L;T / P;Time;Price;Commission;Profit\n";
        problem(
                        upload(account, member(ada), missing.getBytes(StandardCharsets.UTF_8), "true", null),
                        400,
                        "IMPORT_LAYOUT_UNKNOWN")
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("\"Swap\"")));
    }

    @Test
    void import_accountRules_forbiddenNotFoundArchived() throws Exception {
        var adas = account(ada, "Main " + suffix);
        var bobs = account(bob, "Bob " + suffix);

        upload(adas, unverified(ada), html(), "true", null).andExpect(status().isForbidden());
        problem(upload(bobs, member(ada), html(), "true", null), 404, "TRADING_ACCOUNT_NOT_FOUND");
        problem(upload(bobs, administrator(ada), html(), "false", null), 404, "TRADING_ACCOUNT_NOT_FOUND");
        problem(upload(UUID.randomUUID(), member(ada), html(), "true", null), 404, "TRADING_ACCOUNT_NOT_FOUND");
        var version =
                jdbc.queryForObject("SELECT version FROM journal.trading_accounts WHERE id = ?", Long.class, adas);
        var archive = mapper.createObjectNode()
                .put("name", "Main " + suffix)
                .put("platform", "MT5")
                .put("kind", "DEMO")
                .put("currency", "USD")
                .put("serverUtcOffsetMinutes", 120)
                .put("startingBalance", "1000")
                .put("archived", true)
                .put("version", version);
        send(put("/api/v1/journal/accounts/" + adas), member(ada), archive).andExpect(status().isOk());

        problem(upload(adas, member(ada), html(), "true", null), 409, "ACCOUNT_ARCHIVED");
        assertThat(count("SELECT count(*) FROM journal.trades WHERE user_id = ?", bob))
                .isZero();
    }

    @Test
    void import_twoAtOnce_createTheTradesOnce() throws Exception {
        var account = account(ada, "Main " + suffix);
        var calls = new ArrayList<Callable<Integer>>();
        for (var i = 0; i < 2; i++) {
            calls.add(() -> upload(account, member(ada), html(), "false", null)
                    .andReturn()
                    .getResponse()
                    .getStatus());
        }

        var statuses = concurrently(calls);

        assertThat(statuses).containsExactly(201, 201);
        assertThat(count("SELECT count(*) FROM journal.trades WHERE user_id = ? AND account_id = ?", ada, account))
                .isEqualTo(3);
        assertThat(jdbc.queryForList(
                        "SELECT created_count FROM journal.import_batches WHERE user_id = ? ORDER BY created_count",
                        Integer.class,
                        ada))
                .containsExactly(0, 3);
    }

    // --- GET /api/v1/journal/imports, GET /api/v1/journal/imports/{id}

    @Test
    void listMyImports_newestFirst_ofOneAccount_theCallersOnly() throws Exception {
        var main = account(ada, "Main " + suffix);
        var second = account(ada, "Second " + suffix);
        var older = imported(main, ada, fixture("positions.csv"));
        var newer = imported(second, ada, html());
        imported(account(bob, "Bob " + suffix), bob, html());

        var page = read(send(get("/api/v1/journal/imports"), member(ada), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store")));

        assertThat(page.get("total").asLong()).isEqualTo(2);
        assertThat(page.get("items").get(0).get("id"))
                .isEqualTo(newer.get("batch").get("id"));
        assertThat(page.get("items").get(1).get("id"))
                .isEqualTo(older.get("batch").get("id"));
        var ofMain = read(send(get("/api/v1/journal/imports").param("accountId", main.toString()), member(ada), null));
        assertThat(ofMain.get("total").asLong()).isEqualTo(1);
        assertThat(read(send(get("/api/v1/journal/imports"), administrator(bob), null))
                        .get("total")
                        .asLong())
                .isEqualTo(1);
        problem(send(get("/api/v1/journal/imports").param("size", "101"), member(ada), null), 400, "VALIDATION_FAILED");
        send(get("/api/v1/journal/imports"), unverified(ada), null).andExpect(status().isForbidden());
    }

    @Test
    void getMyImport_answersTheReport_anotherMembersIs404() throws Exception {
        var account = account(ada, "Main " + suffix);
        var batchId = imported(account, ada, html()).get("batch").get("id").asText();

        var detail = read(send(get("/api/v1/journal/imports/" + batchId), member(ada), null)
                .andExpect(status().isOk()));

        assertThat(detail.get("batch").get("id").asText()).isEqualTo(batchId);
        assertThat(detail.get("rows")).hasSize(6);
        assertThat(detail.get("rows").get(3).get("reason").asText()).contains("buy limit");
        assertThat(detail.get("createdTradesWithNotes").asInt()).isZero();
        problem(send(get("/api/v1/journal/imports/" + batchId), member(bob), null), 404, "IMPORT_NOT_FOUND");
        problem(send(get("/api/v1/journal/imports/" + batchId), administrator(bob), null), 404, "IMPORT_NOT_FOUND");
        problem(send(get("/api/v1/journal/imports/" + UUID.randomUUID()), member(ada), null), 404, "IMPORT_NOT_FOUND");
        send(get("/api/v1/journal/imports/" + batchId), unverified(ada), null).andExpect(status().isForbidden());
    }

    // --- POST /api/v1/journal/imports/{id}/undo

    @Test
    void undoImport_deletesTheCreatedTradesOnly_once() throws Exception {
        var account = account(ada, "Main " + suffix);
        imported(account, ada, fixture("positions.csv"));
        var second = imported(account, ada, html());
        var secondId = second.get("batch").get("id").asText();
        var created = jdbc.queryForList(
                "SELECT id FROM journal.trades WHERE import_batch_id = ?", UUID.class, UUID.fromString(secondId));
        assertThat(created).hasSize(3);

        problem(
                send(post("/api/v1/journal/imports/" + secondId + "/undo"), member(bob), null),
                404,
                "IMPORT_NOT_FOUND");
        problem(
                send(post("/api/v1/journal/imports/" + secondId + "/undo"), administrator(bob), null),
                404,
                "IMPORT_NOT_FOUND");
        send(post("/api/v1/journal/imports/" + secondId + "/undo"), unverified(ada), null)
                .andExpect(status().isForbidden());
        var undone = read(send(post("/api/v1/journal/imports/" + secondId + "/undo"), member(ada), null)
                .andExpect(status().isOk()));

        assertThat(undone.get("deletedTrades").asInt()).isEqualTo(3);
        assertThat(count("SELECT count(*) FROM journal.trades WHERE user_id = ? AND account_id = ?", ada, account))
                .isEqualTo(2);
        assertThat(count("SELECT count(*) FROM journal.trade_exits WHERE trade_id = ?", created.get(0)))
                .isZero();
        var detail = read(send(get("/api/v1/journal/imports/" + secondId), member(ada), null));
        assertThat(detail.get("batch").get("undoneAt").isNull()).isFalse();
        problem(
                send(post("/api/v1/journal/imports/" + secondId + "/undo"), member(ada), null),
                409,
                "IMPORT_ALREADY_UNDONE");
        problem(
                send(post("/api/v1/journal/imports/" + UUID.randomUUID() + "/undo"), member(ada), null),
                404,
                "IMPORT_NOT_FOUND");
    }

    @Test
    void undoImport_keepsTheTradesTheBatchUpdated() throws Exception {
        var account = account(ada, "Main " + suffix);
        imported(account, ada, html());
        var again = imported(account, ada, html());

        var undone = read(send(
                        post("/api/v1/journal/imports/"
                                + again.get("batch").get("id").asText() + "/undo"),
                        member(ada),
                        null)
                .andExpect(status().isOk()));

        assertThat(undone.get("deletedTrades").asInt()).isZero();
        assertThat(count("SELECT count(*) FROM journal.trades WHERE user_id = ? AND account_id = ?", ada, account))
                .isEqualTo(3);
    }

    @Test
    void undoImport_releasesTheCreatedTradesImages_keepsTheUpdatedTradesImage_countsTradesWithNotes() throws Exception {
        var account = account(ada, "Main " + suffix);
        imported(account, ada, positions("3001"));
        var batchId = imported(account, ada, positions("3001", "3002", "3003", "3004", "3005"))
                .get("batch")
                .get("id")
                .asText();
        var kept = image(position(account, "3001"));
        var released = image(position(account, "3002"));
        writePlan(position(account, "3001"));
        writePlan(position(account, "3002"));
        var link = mapper.createObjectNode()
                .put("url", "https://www.tradingview.com/x/AbC123/")
                .put("stage", "REVIEW");
        send(post("/api/v1/journal/trades/" + position(account, "3003") + "/image-links"), member(ada), link)
                .andExpect(status().isCreated());
        writePlan(position(account, "3004"));
        var keptKey = new StorageKey(imageKey(kept));
        var releasedKey = new StorageKey(imageKey(released));
        assertThat(usage(ada))
                .isEqualTo(kept.get("bytes").asLong() + released.get("bytes").asLong());

        // 3002 (image and plan), 3003 (link) and 3004 (plan); 3005 holds nothing, 3001 is only updated
        var detail = read(send(get("/api/v1/journal/imports/" + batchId), member(ada), null)
                .andExpect(status().isOk()));
        assertThat(detail.get("createdTradesWithNotes").asInt()).isEqualTo(3);

        var undone = read(send(post("/api/v1/journal/imports/" + batchId + "/undo"), member(ada), null)
                .andExpect(status().isOk()));

        assertThat(undone.get("deletedTrades").asInt()).isEqualTo(4);
        assertThat(usage(ada)).isEqualTo(kept.get("bytes").asLong());
        assertThat(storage.exists(releasedKey)).isFalse();
        assertThat(storage.exists(keptKey)).isTrue();
        assertThat(count("SELECT count(*) FROM journal.trade_images WHERE user_id = ?", ada))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM journal.trade_plans WHERE user_id = ?", ada))
                .isEqualTo(1);
    }

    @Test
    void deleteAccount_afterAnUndoneImport_takesItsBatchesWithIt() throws Exception {
        var account = account(ada, "Main " + suffix);
        var batchId = imported(account, ada, html()).get("batch").get("id").asText();
        send(post("/api/v1/journal/imports/" + batchId + "/undo"), member(ada), null)
                .andExpect(status().isOk());

        send(delete("/api/v1/journal/accounts/" + account), member(ada), null).andExpect(status().isNoContent());

        assertThat(count("SELECT count(*) FROM journal.import_batches WHERE id = ?", UUID.fromString(batchId)))
                .isZero();
    }

    // --- data export and account deletion

    @SuppressWarnings("unchecked")
    @Test
    void exportAndAccountDeletion_coverTheOwnersBatches() throws Exception {
        var account = account(ada, "Main " + suffix);
        var batchId = UUID.fromString(
                imported(account, ada, html()).get("batch").get("id").asText());
        imported(account(bob, "Bob " + suffix), bob, html());

        var data = (Map<String, Object>) exporter.export(ada).data();
        var batches = (List<ExportedImportBatch>) data.get("imports");
        assertThat(batches).singleElement().satisfies(batch -> {
            assertThat(batch.id()).isEqualTo(batchId);
            assertThat(batch.createdCount()).isEqualTo(3);
            assertThat(batch.report()).hasSize(6);
        });

        var payload = mapper.createObjectNode().put("userId", ada.toString());
        var event =
                new EventEnvelope(UUID.randomUUID(), "identity.user.deleted", 1, Instant.now(), "identity", payload);
        events.deliverTo(JournalAccountDeletion.NAME, event);

        for (var table : List.of("import_batches", "trades", "trading_accounts")) {
            assertThat(count("SELECT count(*) FROM journal." + table + " WHERE user_id = ?", ada))
                    .as(table)
                    .isZero();
        }
        assertThat(count("SELECT count(*) FROM journal.import_batches WHERE user_id = ?", bob))
                .isEqualTo(1);
    }
}
