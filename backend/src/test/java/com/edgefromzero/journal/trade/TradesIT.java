package com.edgefromzero.journal.trade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.journal.JournalIntegrationTest;
import com.edgefromzero.journal.deletion.infrastructure.JournalAccountDeletion;
import com.edgefromzero.journal.facade.JournalDataExporter;
import com.edgefromzero.journal.trade.application.ExportedTrade;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/**
 * JRN-02 against PostgreSQL: every endpoint's success, validation, forbidden or another member's row (404, also for an
 * Administrator), not found and conflict; the stored figures, Exits and Tags; the Trade filter; and the foreign keys
 * that make an account, Instrument or Setup in use.
 */
class TradesIT extends JournalIntegrationTest {

    private static final String BASE = "/api/v1/journal/trades";
    private static final String ENTRY = "2026-12-01T08:00:00Z";

    @Autowired
    private InProcessEvents events;

    @Autowired
    private JournalDataExporter exporter;

    private UUID account(UUID owner, String name) throws Exception {
        var body = mapper.createObjectNode()
                .put("name", name)
                .put("platform", "MT5")
                .put("kind", "DEMO")
                .put("currency", "USD")
                .put("serverUtcOffsetMinutes", 0)
                .put("startingBalance", "1000");
        return id(
                read(send(post("/api/v1/journal/accounts"), member(owner), body).andExpect(status().isCreated())));
    }

    /** The owner's Instrument of {@code symbol} (the defaults are copied on the first read). */
    private UUID instrument(UUID owner, String symbol) throws Exception {
        var page = read(send(get("/api/v1/journal/instruments").param("size", "100"), member(owner), null)
                .andExpect(status().isOk()));
        for (var item : page.get("items")) {
            if (item.get("symbol").asText().equals(symbol)) {
                return id(item);
            }
        }
        throw new AssertionError("No instrument " + symbol);
    }

    private JsonNode setup(UUID owner, String name) throws Exception {
        var body = mapper.createObjectNode().put("name", name);
        body.putArray("timeframes").add("H1");
        body.putArray("rules");
        body.putArray("confluences");
        return read(send(post("/api/v1/journal/setups"), member(owner), body).andExpect(status().isCreated()));
    }

    private void retire(UUID owner, JsonNode setup) throws Exception {
        var body = mapper.createObjectNode()
                .put("name", setup.get("name").asText())
                .put("active", false)
                .put("version", setup.get("version").asLong());
        body.putArray("timeframes").add("H1");
        body.putArray("rules");
        body.putArray("confluences");
        send(put("/api/v1/journal/setups/" + id(setup)), member(owner), body).andExpect(status().isOk());
    }

    /** A Member with an account and their XAUUSD Instrument. */
    private record Book(UUID owner, UUID account, UUID instrument) {}

    private Book book(UUID owner) throws Exception {
        return new Book(owner, account(owner, "Main " + suffix), instrument(owner, "XAUUSD"));
    }

    private ObjectNode trade(Book book, String status) {
        var body = mapper.createObjectNode()
                .put("accountId", book.account().toString())
                .put("instrumentId", book.instrument().toString())
                .put("direction", "LONG")
                .put("status", status)
                .put("commission", "-2")
                .put("swap", "0");
        body.putArray("exits");
        body.putArray("tags");
        if (status.equals("PLANNED")) {
            body.putObject("planned")
                    .put("entry", "2000.00")
                    .put("sl", "1990.00")
                    .put("tp", "2030.00")
                    .put("size", "1");
        } else {
            body.put("openedAt", ENTRY)
                    .put("entryPrice", "2000.00")
                    .put("size", "2")
                    .put("initialSl", "1990.00");
        }
        return body;
    }

    private static ObjectNode exit(ObjectNode body, String exitedAt, String price, String size) {
        body.withArray("exits")
                .addObject()
                .put("exitedAt", exitedAt)
                .put("price", price)
                .put("size", size);
        return body;
    }

    private JsonNode created(UUID owner, ObjectNode body) throws Exception {
        return read(send(post(BASE), member(owner), body).andExpect(status().isCreated()));
    }

    private ResultActions conflict(ResultActions result, String code) throws Exception {
        return result.andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(code));
    }

    private ResultActions invalid(ResultActions result) throws Exception {
        return result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    private ResultActions notFound(ResultActions result, String code) throws Exception {
        return result.andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(code));
    }

    private int rows(String table, UUID tradeId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM journal." + table + " WHERE trade_id = ?", Integer.class, tradeId);
    }

    private ObjectNode version(JsonNode trade) {
        return mapper.createObjectNode().put("version", trade.get("version").asLong());
    }

    private ObjectNode exits(JsonNode trade, String... priceSizePairs) {
        var body = version(trade);
        var exits = body.putArray("exits");
        for (var i = 0; i < priceSizePairs.length; i += 2) {
            exits.addObject()
                    .put("exitedAt", "2026-12-01T09:0" + i + ":00Z")
                    .put("price", priceSizePairs[i])
                    .put("size", priceSizePairs[i + 1]);
        }
        return body;
    }

    // --- POST /api/v1/journal/trades

    @Test
    void createTrade_closedWithPartialExits_storesTheComputedFigures() throws Exception {
        var book = book(ada);
        var body = exit(
                exit(trade(book, "CLOSED"), "2026-12-01T09:30:00Z", "1995.00", "1"),
                "2026-12-01T08:30:00Z",
                "2010.00",
                "1");
        body.put("timeframe", "H1").put("swap", "-0.5");
        body.putArray("tags").add("London").add("breakout").add("london");

        var trade = read(send(post(BASE), member(ada), body)
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "private, no-store")));

        assertThat(trade.get("status").asText()).isEqualTo("CLOSED");
        assertThat(trade.get("closedAt").asText()).isEqualTo("2026-12-01T09:30:00Z");
        assertThat(trade.get("grossResult").asText()).isEqualTo("500"); // +1000 − 500
        assertThat(trade.get("netResult").asText()).isEqualTo("497.5"); // − 2 − 0.5
        assertThat(trade.get("initialRisk").asText()).isEqualTo("2000"); // 10 / 0.01 × 1 × 2
        assertThat(trade.get("rMultiple").asText()).isEqualTo("0.25"); // (10 − 5) / (10 × 2)
        assertThat(trade.get("durationSeconds").asLong()).isEqualTo(5400);
        assertThat(trade.get("currency").asText()).isEqualTo("USD");
        assertThat(trade.get("symbol").asText()).isEqualTo("XAUUSD");
        assertThat(trade.get("timeframe").asText()).isEqualTo("H1");
        assertThat(trade.get("source").asText()).isEqualTo("MANUAL");
        assertThat(trade.get("tags")).extracting(JsonNode::asText).containsExactly("breakout", "london");
        assertThat(trade.get("exits")).extracting(e -> e.get("price").asText()).containsExactly("2010", "1995");
        assertThat(trade.at("/planVsExecution/entry/actual").asText()).isEqualTo("2000");
        assertThat(trade.at("/planVsExecution/entry/planned").isNull()).isTrue();
        var id = id(trade);
        assertThat(rows("trade_exits", id)).isEqualTo(2);
        assertThat(rows("trade_tags", id)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT net_result FROM journal.trades WHERE id = ?", BigDecimal.class, id))
                .isEqualByComparingTo("497.5");
    }

    @Test
    void createTrade_usdjpyShort_isComputedInTheAccountCurrency() throws Exception {
        var book = new Book(ada, account(ada, "Yen " + suffix), instrument(ada, "USDJPY"));
        var body = trade(book, "CLOSED")
                .put("direction", "SHORT")
                .put("entryPrice", "150.123")
                .put("size", "0.3")
                .put("initialSl", "150.456")
                .put("commission", "0");
        exit(body, "2026-12-01T09:00:00Z", "149.900", "0.1");
        exit(body, "2026-12-01T10:00:00Z", "150.000", "0.2");

        var trade = created(ada, body);

        assertThat(trade.get("grossResult").asText()).isEqualTo("31.423");
        assertThat(trade.get("rMultiple").asText()).isEqualTo("0.4695");
    }

    @Test
    void createTrade_planned_showsThePlanAndNoExecution() throws Exception {
        var trade = created(ada, trade(book(ada), "PLANNED"));

        assertThat(trade.get("status").asText()).isEqualTo("PLANNED");
        assertThat(trade.get("openedAt").isNull()).isTrue();
        assertThat(trade.get("netResult").isNull()).isTrue();
        assertThat(trade.at("/planned/sl").asText()).isEqualTo("1990");
        assertThat(trade.at("/planVsExecution/size/planned").asText()).isEqualTo("1");
        assertThat(trade.get("version").asLong()).isZero();
    }

    @Test
    void createTrade_brokenFields_isValidationFailed() throws Exception {
        var book = book(ada);
        invalid(send(post(BASE), member(ada), trade(book, "OPEN").putNull("accountId")));
        invalid(send(post(BASE), member(ada), trade(book, "OPEN").put("entryPrice", "2000.123")));
        invalid(send(post(BASE), member(ada), trade(book, "OPEN").put("size", "0.00001")));
        invalid(send(post(BASE), member(ada), trade(book, "OPEN").put("direction", "UP")));
        invalid(send(post(BASE), member(ada), trade(book, "OPEN").put("timeframe", "H2")));
        var noEntryTime = trade(book, "OPEN");
        noEntryTime.remove("openedAt");
        invalid(send(post(BASE), member(ada), noEntryTime));
        var noPlannedSl = trade(book, "PLANNED");
        ((ObjectNode) noPlannedSl.get("planned")).remove("sl");
        invalid(send(post(BASE), member(ada), noPlannedSl));
        invalid(send(post(BASE), member(ada), trade(book, "PLANNED").put("entryPrice", "2000")));
        invalid(send(post(BASE), member(ada), exit(trade(book, "CLOSED"), ENTRY, "2010", "1")));
        var tooManyTags = trade(book, "OPEN");
        for (var i = 0; i < 11; i++) {
            tooManyTags.withArray("tags").add("t" + i);
        }
        invalid(send(post(BASE), member(ada), tooManyTags));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM journal.trades WHERE user_id = ?", Integer.class, ada))
                .isZero();
    }

    @Test
    void createTrade_exitsThatDoNotFit_isExitsInvalid() throws Exception {
        var book = book(ada);
        conflict(
                send(post(BASE), member(ada), exit(trade(book, "OPEN"), "2026-12-01T09:00:00Z", "2010", "3")),
                "TRADE_EXITS_INVALID");
        conflict(
                send(post(BASE), member(ada), exit(trade(book, "OPEN"), "2026-12-01T07:59:59Z", "2010", "1")),
                "TRADE_EXITS_INVALID");
        conflict(
                send(post(BASE), member(ada), exit(trade(book, "OPEN"), "2026-12-01T09:00:00Z", "2010", "0")),
                "TRADE_EXITS_INVALID");
    }

    @Test
    void createTrade_anotherMembersOrUnknownReferences_isNotFoundOfItsKind() throws Exception {
        var adas = book(ada);
        var bobs = book(bob);
        var bobsSetup = id(setup(bob, "Bob's"));

        notFound(
                send(
                        post(BASE),
                        member(ada),
                        trade(adas, "OPEN").put("accountId", bobs.account().toString())),
                "TRADING_ACCOUNT_NOT_FOUND");
        notFound(
                send(
                        post(BASE),
                        member(ada),
                        trade(adas, "OPEN")
                                .put("instrumentId", bobs.instrument().toString())),
                "INSTRUMENT_NOT_FOUND");
        notFound(
                send(post(BASE), member(ada), trade(adas, "OPEN").put("setupId", bobsSetup.toString())),
                "SETUP_NOT_FOUND");
        notFound(
                send(
                        post(BASE),
                        member(ada),
                        trade(adas, "OPEN").put("setupId", UUID.randomUUID().toString())),
                "SETUP_NOT_FOUND");
    }

    @Test
    void createTrade_archivedAccountOrRetiredSetup_isConflict() throws Exception {
        var book = book(ada);
        var account = read(send(get("/api/v1/journal/accounts").param("archived", "all"), member(ada), null))
                .get("items")
                .get(0);
        var archive = mapper.createObjectNode()
                .put("name", account.get("name").asText())
                .put("platform", "MT5")
                .put("kind", "DEMO")
                .put("currency", "USD")
                .put("serverUtcOffsetMinutes", 0)
                .put("startingBalance", "1000")
                .put("archived", true)
                .put("version", account.get("version").asLong());
        send(put("/api/v1/journal/accounts/" + book.account()), member(ada), archive)
                .andExpect(status().isOk());
        conflict(send(post(BASE), member(ada), trade(book, "OPEN")), "ACCOUNT_ARCHIVED");

        var live = new Book(ada, account(ada, "Live " + suffix), book.instrument());
        var setup = setup(ada, "Retired " + suffix);
        retire(ada, setup);
        conflict(
                send(
                        post(BASE),
                        member(ada),
                        trade(live, "OPEN").put("setupId", id(setup).toString())),
                "SETUP_RETIRED");
    }

    @Test
    void createTrade_withoutJournalUse_isForbidden() throws Exception {
        var book = book(ada);

        send(post(BASE), unverified(ada), trade(book, "OPEN")).andExpect(status().isForbidden());
        send(get(BASE), unverified(ada), null).andExpect(status().isForbidden());
        send(post(BASE), null, trade(book, "OPEN")).andExpect(status().isUnauthorized());
    }

    // --- GET /api/v1/journal/trades/{id}

    @Test
    void getMyTrade_ownTradeAnswersAndAnotherMembersIsNotFoundAlsoForAnAdministrator() throws Exception {
        var trade = created(ada, trade(book(ada), "OPEN"));

        var read = read(send(get(BASE + "/" + id(trade)), member(ada), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store")));
        assertThat(read.get("accountName").asText()).startsWith("Main ");
        assertThat(read.get("initialRisk").asText()).isEqualTo("2000");

        notFound(send(get(BASE + "/" + id(trade)), member(bob), null), "TRADE_NOT_FOUND");
        notFound(send(get(BASE + "/" + id(trade)), administrator(bob), null), "TRADE_NOT_FOUND");
        notFound(send(get(BASE + "/" + UUID.randomUUID()), member(ada), null), "TRADE_NOT_FOUND");
        send(get(BASE + "/" + id(trade)), unverified(ada), null).andExpect(status().isForbidden());
    }

    // --- PUT /api/v1/journal/trades/{id}

    @Test
    void updateTrade_replacesTheFieldsAndTagsAndRecomputes() throws Exception {
        var book = book(ada);
        var body = exit(trade(book, "CLOSED"), "2026-12-01T09:00:00Z", "2010.00", "2");
        body.putArray("tags").add("old").add("kept");
        var trade = created(ada, body);
        var edit = trade(book, "CLOSED")
                .put("initialSl", "1995.00")
                .put("version", trade.get("version").asLong());
        edit.remove("status");
        edit.remove("exits");
        edit.putArray("tags").add("kept").add("new");
        var setup = id(setup(ada, "Breakout " + suffix));
        edit.put("setupId", setup.toString());

        var updated = read(send(put(BASE + "/" + id(trade)), member(ada), edit).andExpect(status().isOk()));

        assertThat(updated.get("rMultiple").asText()).isEqualTo("2"); // 10 / 5
        assertThat(updated.get("status").asText()).isEqualTo("CLOSED");
        assertThat(updated.get("setupName").asText()).isEqualTo("Breakout " + suffix);
        assertThat(updated.get("tags")).extracting(JsonNode::asText).containsExactly("kept", "new");
        assertThat(updated.get("version").asLong())
                .isEqualTo(trade.get("version").asLong() + 1);
        assertThat(rows("trade_tags", id(trade))).isEqualTo(2);
        assertThat(rows("trade_exits", id(trade))).isEqualTo(1);

        conflict(send(put(BASE + "/" + id(trade)), member(ada), edit), "CONFLICT"); // the old version again
        edit.put("version", updated.get("version").asLong());
        invalid(send(put(BASE + "/" + id(trade)), member(ada), edit.deepCopy().putNull("entryPrice")));
        invalid(send(put(BASE + "/" + id(trade)), member(ada), edit.deepCopy().put("commission", "1.00001")));
        notFound(send(put(BASE + "/" + id(trade)), member(bob), edit), "TRADE_NOT_FOUND");
        notFound(send(put(BASE + "/" + UUID.randomUUID()), member(ada), edit), "TRADE_NOT_FOUND");
        var retired = setup(ada, "Old " + suffix);
        retire(ada, retired);
        conflict(
                send(
                        put(BASE + "/" + id(trade)),
                        member(ada),
                        edit.deepCopy().put("setupId", id(retired).toString())),
                "SETUP_RETIRED");
        conflict(
                send(put(BASE + "/" + id(trade)), member(ada), edit.deepCopy().put("size", "1")),
                "TRADE_EXITS_INVALID");
    }

    @Test
    void updateTrade_retiredSetupAlreadyOnTheTrade_stays() throws Exception {
        var book = book(ada);
        var setup = setup(ada, "Keeps " + suffix);
        var trade = created(ada, trade(book, "OPEN").put("setupId", id(setup).toString()));
        retire(ada, read(send(get("/api/v1/journal/setups/" + id(setup)), member(ada), null)));
        var edit = trade(book, "OPEN")
                .put("setupId", id(setup).toString())
                .put("finalSl", "2001.00")
                .put("version", trade.get("version").asLong());
        edit.remove("status");
        edit.remove("exits");

        var updated = read(send(put(BASE + "/" + id(trade)), member(ada), edit).andExpect(status().isOk()));

        assertThat(updated.get("setupId").asText()).isEqualTo(id(setup).toString());
        assertThat(updated.get("finalSl").asText()).isEqualTo("2001");
    }

    // --- POST /api/v1/journal/trades/{id}/open

    @Test
    void openTrade_planned_isOpenAndThenRefusesASecondOpen() throws Exception {
        var trade = created(ada, trade(book(ada), "PLANNED"));
        var open = version(trade)
                .put("openedAt", ENTRY)
                .put("entryPrice", "2001.00")
                .put("size", "1")
                .put("initialSl", "1991.00");

        invalid(send(
                post(BASE + "/" + id(trade) + "/open"),
                member(ada),
                open.deepCopy().putNull("entryPrice")));
        notFound(send(post(BASE + "/" + id(trade) + "/open"), member(bob), open), "TRADE_NOT_FOUND");
        conflict(
                send(
                        post(BASE + "/" + id(trade) + "/open"),
                        member(ada),
                        open.deepCopy().put("version", 9)),
                "CONFLICT");
        var opened = read(
                send(post(BASE + "/" + id(trade) + "/open"), member(ada), open).andExpect(status().isOk()));

        assertThat(opened.get("status").asText()).isEqualTo("OPEN");
        assertThat(opened.at("/planVsExecution/entry/planned").asText()).isEqualTo("2000");
        assertThat(opened.at("/planVsExecution/entry/actual").asText()).isEqualTo("2001");
        assertThat(opened.get("initialRisk").asText()).isEqualTo("1000");
        conflict(
                send(
                        post(BASE + "/" + id(trade) + "/open"),
                        member(ada),
                        open.put("version", opened.get("version").asLong())),
                "TRADE_TRANSITION_INVALID");
    }

    // --- PUT /api/v1/journal/trades/{id}/exits

    @Test
    void replaceTradeExits_derivesTheStatusAndKeepsAClosedTradeClosed() throws Exception {
        var trade = created(ada, trade(book(ada), "OPEN"));

        var partial = read(send(put(BASE + "/" + id(trade) + "/exits"), member(ada), exits(trade, "2010", "1"))
                .andExpect(status().isOk()));
        assertThat(partial.get("status").asText()).isEqualTo("OPEN");
        assertThat(partial.get("netResult").isNull()).isTrue();

        var closed =
                read(send(put(BASE + "/" + id(trade) + "/exits"), member(ada), exits(partial, "2010", "1", "1990", "1"))
                        .andExpect(status().isOk()));
        assertThat(closed.get("status").asText()).isEqualTo("CLOSED");
        assertThat(closed.get("grossResult").asText()).isEqualTo("0");
        assertThat(closed.get("netResult").asText()).isEqualTo("-2");
        assertThat(closed.get("rMultiple").asText()).isEqualTo("0");

        conflict(
                send(put(BASE + "/" + id(trade) + "/exits"), member(ada), exits(closed, "2010", "1")),
                "TRADE_TRANSITION_INVALID");
        conflict(
                send(put(BASE + "/" + id(trade) + "/exits"), member(ada), exits(closed, "2010", "3")),
                "TRADE_EXITS_INVALID");
        conflict(
                send(put(BASE + "/" + id(trade) + "/exits"), member(ada), exits(closed, "2010", "-1", "2010", "3")),
                "TRADE_EXITS_INVALID");
        conflict(send(put(BASE + "/" + id(trade) + "/exits"), member(ada), exits(partial, "2010", "2")), "CONFLICT");
        invalid(send(put(BASE + "/" + id(trade) + "/exits"), member(ada), version(closed)));
        notFound(
                send(put(BASE + "/" + id(trade) + "/exits"), member(bob), exits(closed, "2010", "2")),
                "TRADE_NOT_FOUND");
        assertThat(rows("trade_exits", id(trade))).isEqualTo(2);
    }

    @Test
    void replaceTradeExits_typedResult_isKeptAndMarked() throws Exception {
        var trade = created(ada, trade(book(ada), "OPEN"));
        var body = exits(trade, "2010", "2");
        ((ObjectNode) body.get("exits").get(0)).put("result", "1999.99");

        var closed = read(
                send(put(BASE + "/" + id(trade) + "/exits"), member(ada), body).andExpect(status().isOk()));

        assertThat(closed.at("/exits/0/result").asText()).isEqualTo("1999.99");
        assertThat(closed.at("/exits/0/resultEntered").asBoolean()).isTrue();
        assertThat(closed.get("grossResult").asText()).isEqualTo("1999.99");
        assertThat(closed.get("rMultiple").asText()).isEqualTo("1");
    }

    @Test
    void replaceTradeExits_plannedTrade_isTransitionInvalid() throws Exception {
        var trade = created(ada, trade(book(ada), "PLANNED"));

        conflict(
                send(put(BASE + "/" + id(trade) + "/exits"), member(ada), exits(trade, "2010", "1")),
                "TRADE_TRANSITION_INVALID");
    }

    // --- POST /api/v1/journal/trades/{id}/cancel

    @Test
    void cancelTrade_planned_isCancelledAndOtherStatusesRefuse() throws Exception {
        var book = book(ada);
        var planned = created(ada, trade(book, "PLANNED"));
        var open = created(ada, trade(book, "OPEN"));

        invalid(send(post(BASE + "/" + id(planned) + "/cancel"), member(ada), mapper.createObjectNode()));
        notFound(send(post(BASE + "/" + id(planned) + "/cancel"), member(bob), version(planned)), "TRADE_NOT_FOUND");
        var cancelled = read(send(post(BASE + "/" + id(planned) + "/cancel"), member(ada), version(planned))
                .andExpect(status().isOk()));

        assertThat(cancelled.get("status").asText()).isEqualTo("CANCELLED");
        conflict(
                send(post(BASE + "/" + id(planned) + "/cancel"), member(ada), version(cancelled)),
                "TRADE_TRANSITION_INVALID");
        conflict(send(post(BASE + "/" + id(open) + "/cancel"), member(ada), version(open)), "TRADE_TRANSITION_INVALID");
    }

    // --- DELETE /api/v1/journal/trades/{id}

    @Test
    void deleteTrade_ownTrade_goesWithItsExitsAndTags() throws Exception {
        var body = exit(trade(book(ada), "OPEN"), "2026-12-01T09:00:00Z", "2010", "1");
        body.putArray("tags").add("gone");
        var trade = created(ada, body);

        notFound(send(delete(BASE + "/" + id(trade)), member(bob), null), "TRADE_NOT_FOUND");
        notFound(send(delete(BASE + "/" + id(trade)), administrator(bob), null), "TRADE_NOT_FOUND");
        send(delete(BASE + "/" + id(trade)), unverified(ada), null).andExpect(status().isForbidden());
        send(delete(BASE + "/" + id(trade)), member(ada), null).andExpect(status().isNoContent());

        assertThat(rows("trade_exits", id(trade))).isZero();
        assertThat(rows("trade_tags", id(trade))).isZero();
        notFound(send(delete(BASE + "/" + id(trade)), member(ada), null), "TRADE_NOT_FOUND");
    }

    // --- GET /api/v1/journal/trades

    @Test
    void listMyTrades_filtersAndOrdersTheOwnersTradesOnly() throws Exception {
        var book = book(ada);
        var other = account(ada, "Other " + suffix);
        var setup = id(setup(ada, "Listed " + suffix));
        var first = created(ada, trade(book, "OPEN").put("openedAt", "2026-11-01T08:00:00Z"));
        var tagged = trade(book, "OPEN").put("openedAt", "2026-11-15T08:00:00Z").put("setupId", setup.toString());
        tagged.putArray("tags").add("london");
        var second = created(ada, tagged);
        var third = created(
                ada,
                exit(trade(new Book(ada, other, book.instrument()), "CLOSED"), "2026-12-01T09:00:00Z", "2010", "2"));
        created(bob, trade(book(bob), "OPEN"));

        var all = read(send(get(BASE), member(ada), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store")));
        assertThat(all.get("total").asLong()).isEqualTo(3);
        assertThat(all.get("items"))
                .extracting(item -> item.get("id").asText())
                .containsExactly(
                        id(third).toString(), id(second).toString(), id(first).toString());
        var closed = all.get("items").get(0);
        assertThat(closed.get("netResult").asText()).isEqualTo("1998");
        assertThat(closed.get("rMultiple").asText()).isEqualTo("1");
        assertThat(closed.get("currency").asText()).isEqualTo("USD");
        assertThat(all.get("items").get(1).get("setupName").asText()).isEqualTo("Listed " + suffix);

        assertThat(ids(get(BASE).param("accountId", other.toString()))).containsExactly(id(third));
        assertThat(ids(get(BASE)
                        .param("accountId", other.toString())
                        .param("accountId", book.account().toString())))
                .hasSize(3);
        assertThat(ids(get(BASE).param("setupId", setup.toString()))).containsExactly(id(second));
        assertThat(ids(get(BASE).param("status", "CLOSED"))).containsExactly(id(third));
        assertThat(ids(get(BASE).param("tag", "London"))).containsExactly(id(second));
        assertThat(ids(get(BASE).param("instrumentId", book.instrument().toString())))
                .hasSize(3);
        assertThat(ids(get(BASE).param("from", "2026-11-15T08:00:00Z").param("to", "2026-12-01T08:00:00Z")))
                .containsExactly(id(second));
        assertThat(ids(get(BASE).param("size", "1").param("page", "1"))).containsExactly(id(second));
        // Another member's ids never reveal their rows.
        assertThat(read(send(get(BASE).param("accountId", book.account().toString()), member(bob), null))
                        .get("total")
                        .asLong())
                .isZero();
        assertThat(read(send(get(BASE).param("accountId", book.account().toString()), administrator(bob), null))
                        .get("total")
                        .asLong())
                .isZero();
    }

    @Test
    void listMyTrades_brokenParameters_isValidationFailed() throws Exception {
        invalid(send(get(BASE).param("status", "DONE"), member(ada), null));
        invalid(send(get(BASE).param("size", "101"), member(ada), null));
        invalid(send(get(BASE).param("from", "yesterday"), member(ada), null));
        invalid(send(get(BASE).param("tag", "no spaces"), member(ada), null));
    }

    private List<UUID> ids(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request)
            throws Exception {
        var page = read(send(request, member(ada), null).andExpect(status().isOk()));
        var ids = new ArrayList<UUID>();
        page.get("items").forEach(item -> ids.add(id(item)));
        return ids;
    }

    // --- The foreign keys JRN-01 and JRN-04 translate (decision 34)

    @Test
    void deletingAnAccountInstrumentOrSetupInUse_isInUse() throws Exception {
        var book = book(ada);
        var setup = id(setup(ada, "Used " + suffix));
        var trade = created(ada, trade(book, "OPEN").put("setupId", setup.toString()));

        conflict(send(delete("/api/v1/journal/accounts/" + book.account()), member(ada), null), "ACCOUNT_IN_USE");
        conflict(
                send(delete("/api/v1/journal/instruments/" + book.instrument()), member(ada), null),
                "INSTRUMENT_IN_USE");
        conflict(send(delete("/api/v1/journal/setups/" + setup), member(ada), null), "SETUP_IN_USE");

        send(delete(BASE + "/" + id(trade)), member(ada), null).andExpect(status().isNoContent());
        send(delete("/api/v1/journal/setups/" + setup), member(ada), null).andExpect(status().isNoContent());
        send(delete("/api/v1/journal/accounts/" + book.account()), member(ada), null)
                .andExpect(status().isNoContent());
        send(delete("/api/v1/journal/instruments/" + book.instrument()), member(ada), null)
                .andExpect(status().isNoContent());
    }

    // --- Data export and account deletion (decision 32)

    @SuppressWarnings("unchecked")
    @Test
    void exportAndAccountDeletion_coverTheOwnersTradesWithExitsAndTags() throws Exception {
        var body = exit(trade(book(ada), "CLOSED"), "2026-12-01T09:00:00Z", "2010", "2");
        body.putArray("tags").add("exported");
        var adas = created(ada, body);
        var bobs = created(bob, trade(book(bob), "OPEN"));

        var data = (Map<String, Object>) exporter.export(ada).data();
        var trades = (List<ExportedTrade>) data.get("trades");
        assertThat(trades).singleElement().satisfies(trade -> {
            assertThat(trade.id()).isEqualTo(id(adas));
            assertThat(trade.exits()).hasSize(1);
            assertThat(trade.tags()).containsExactly("exported");
            assertThat(trade.netResult()).isEqualTo("1998");
        });

        var payload = mapper.createObjectNode().put("userId", ada.toString());
        var event =
                new EventEnvelope(UUID.randomUUID(), "identity.user.deleted", 1, Instant.now(), "identity", payload);
        events.deliverTo(JournalAccountDeletion.NAME, event);

        for (var table : List.of("trades", "trade_exits", "trade_tags", "trading_accounts", "instruments")) {
            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM journal." + table + " WHERE user_id = ?", Integer.class, ada))
                    .as(table)
                    .isZero();
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM journal.trades WHERE id = ?", Integer.class, id(bobs)))
                .isEqualTo(1);
    }
}
