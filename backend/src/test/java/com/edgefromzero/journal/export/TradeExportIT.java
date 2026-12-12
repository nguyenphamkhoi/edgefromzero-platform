package com.edgefromzero.journal.export;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.journal.JournalIntegrationTest;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * JRN-14 against PostgreSQL: the CSV of the caller's Trades of the Trade filter with every field (Plan, checklist,
 * Review, Mistakes, Tags, Exits, image count), the formula guard and the quoting, newest entry first; the filter applied;
 * a malformed filter (400), forbidden, another member's Trades absent (also for an Administrator's token), an unknown
 * account (header only), more than 20 000 Trades ({@code 400 EXPORT_TOO_LARGE}).
 */
class TradeExportIT extends JournalIntegrationTest {

    private static final String TRADES = "/api/v1/journal/trades";
    private static final String EXPORT = TRADES + "/export";
    private static final Instant START = Instant.parse("2026-12-01T08:00:00Z");

    private record Book(UUID account, UUID instrument) {}

    // --- helpers

    private Book book(UUID owner) throws Exception {
        var body = mapper.createObjectNode()
                .put("name", "Main " + suffix)
                .put("platform", "MT5")
                .put("kind", "DEMO")
                .put("currency", "USD")
                .put("serverUtcOffsetMinutes", 0)
                .put("startingBalance", "1000");
        var account = id(
                read(send(post("/api/v1/journal/accounts"), member(owner), body).andExpect(status().isCreated())));
        var page = read(send(get("/api/v1/journal/instruments").param("size", "100"), member(owner), null)
                .andExpect(status().isOk()));
        for (var item : page.get("items")) {
            if (item.get("symbol").asText().equals("XAUUSD")) {
                return new Book(account, id(item));
            }
        }
        throw new AssertionError("No instrument XAUUSD");
    }

    /** A Trade opened {@code hour} hours after the start, closed 30 minutes later when {@code closed}. */
    private UUID trade(UUID owner, Book book, int hour, boolean closed, String... tags) throws Exception {
        var openedAt = START.plus(hour, ChronoUnit.HOURS);
        var body = mapper.createObjectNode()
                .put("accountId", book.account().toString())
                .put("instrumentId", book.instrument().toString())
                .put("direction", "LONG")
                .put("status", closed ? "CLOSED" : "OPEN")
                .put("commission", "-1.5")
                .put("swap", "0")
                .put("openedAt", openedAt.toString())
                .put("entryPrice", "2000.00")
                .put("size", "1")
                .put("initialSl", "1990.00");
        var exits = body.putArray("exits");
        var tagArray = body.putArray("tags");
        Arrays.stream(tags).forEach(tagArray::add);
        if (closed) {
            exits.addObject()
                    .put("exitedAt", openedAt.plus(30, ChronoUnit.MINUTES).toString())
                    .put("price", "2010.00")
                    .put("size", "1");
        }
        return id(read(send(post(TRADES), member(owner), body).andExpect(status().isCreated())));
    }

    private void plan(UUID owner, UUID trade) throws Exception {
        var plan = mapper.createObjectNode()
                .put("thesis", "=SUM(A1)")
                .put("htfContext", "H4 uptrend")
                .put("rationale", "Retest, then \"break\"\nSL under the sweep")
                .put("invalidation", "A close below 1990")
                .put("confidence", 4)
                .put("emotionBeforeIntensity", 2)
                .putNull("setupId");
        plan.putArray("confluences").add("Session open").add("Liquidity sweep");
        plan.putArray("emotionsBefore").add("CALM");
        plan.putArray("checklist")
                .add(mapper.createObjectNode()
                        .put("itemKey", "rule:x:1")
                        .put("itemText", "Trend on H4")
                        .put("answer", "YES"));
        send(put(TRADES + "/" + trade + "/plan"), member(owner), plan).andExpect(status().isOk());
    }

    private void review(UUID owner, UUID trade) throws Exception {
        var mistake = id(read(send(
                        post("/api/v1/journal/mistakes"),
                        member(owner),
                        mapper.createObjectNode().put("group", "EXECUTION").put("name", "Moved SL " + suffix))
                .andExpect(status().isCreated())));
        var body = mapper.createObjectNode()
                .put("planFollowed", "YES")
                .put("emotionAfterIntensity", 3)
                .put("wentWell", "Waited, then entered")
                .put("lesson", "Leave the stop");
        body.putArray("emotionsAfter").add("CALM");
        body.putArray("mistakes")
                .addObject()
                .put("mistakeId", mistake.toString())
                .put("costR", "0.5");
        send(put(TRADES + "/" + trade + "/review"), member(owner), body).andExpect(status().isOk());
    }

    private ResultActions export(String token, String... params) throws Exception {
        MockHttpServletRequestBuilder request = get(EXPORT);
        for (var i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        return send(request, token, null);
    }

    private static String body(ResultActions result) throws Exception {
        return new String(result.andReturn().getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    /** The data lines of the file (the BOM and the header row dropped), split on CRLF outside quotes. */
    private static List<String> records(String csv) {
        assertThat(csv).startsWith("﻿id,account,account_currency,instrument,");
        var records = new java.util.ArrayList<String>();
        var current = new StringBuilder();
        var quoted = false;
        for (var i = 1; i < csv.length(); i++) {
            var c = csv.charAt(i);
            if (c == '"') {
                quoted = !quoted;
            }
            if (!quoted && c == '\r' && i + 1 < csv.length() && csv.charAt(i + 1) == '\n') {
                records.add(current.toString());
                current.setLength(0);
                i++;
            } else {
                current.append(c);
            }
        }
        assertThat(current).isEmpty();
        return records.subList(1, records.size());
    }

    private static void problem(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    // --- GET /api/v1/journal/trades/export

    @Test
    void exportMyTrades_everyField_guardedQuotedNewestFirst_otherMembersAbsent() throws Exception {
        var book = book(ada);
        var older = trade(ada, book, 0, true, "london", "a-plus");
        plan(ada, older);
        review(ada, older);
        var newer = trade(ada, book, 5, false);
        var bobs = trade(bob, book(bob), 1, true);

        var result = export(member(ada))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andExpect(content().encoding(StandardCharsets.UTF_8))
                .andExpect(header().string(
                                "Content-Disposition", "attachment; filename=\"journal-trades-" + today() + ".csv\""))
                .andExpect(header().string("Cache-Control", "no-store"));

        var records = records(body(result));
        assertThat(records).hasSize(2);
        assertThat(records.get(0)).startsWith(newer + ",Main " + suffix + ",USD,XAUUSD,LONG,OPEN,");
        var full = records.get(1);
        assertThat(full)
                .startsWith(older + ",Main " + suffix + ",USD,XAUUSD,LONG,CLOSED,")
                .contains(",2026-12-01T08:00:00Z,2000,1,1990,")
                .contains(",2026-12-01T08:30:00Z@2010×1,2026-12-01T08:30:00Z,'-1.5,0,")
                .contains(",1800,MANUAL,")
                .contains(",a-plus; london,")
                .contains(",'=SUM(A1),Session open; Liquidity sweep,H4 uptrend,")
                .contains(",\"Retest, then \"\"break\"\"\nSL under the sweep\",A close below 1990,4,CALM,2,")
                .contains(",Trend on H4=YES,YES,Moved SL " + suffix + " (0.5 R),CALM,3,\"Waited, then entered\",")
                .doesNotContain(bobs.toString());
        assertThat(full).endsWith(",Leave the stop,,0");
    }

    @Test
    void exportMyTrades_filter_exportsOnlyMatchingTrades() throws Exception {
        var book = book(ada);
        var closed = trade(ada, book, 0, true, "london");
        var open = trade(ada, book, 1, false);

        var onlyOpen = records(body(export(member(ada), "status", "OPEN").andExpect(status().isOk())));
        var tagged = records(body(export(member(ada), "tag", "london").andExpect(status().isOk())));
        var toReview = records(body(export(member(ada), "toReview", "true").andExpect(status().isOk())));

        assertThat(onlyOpen).hasSize(1).first().asString().startsWith(open.toString());
        assertThat(tagged).hasSize(1).first().asString().startsWith(closed.toString());
        assertThat(toReview).hasSize(1).first().asString().startsWith(closed.toString());
    }

    @Test
    void exportMyTrades_malformedFilter_isRefused() throws Exception {
        problem(export(member(ada), "status", "BOGUS"), 400, "VALIDATION_FAILED");
        problem(export(member(ada), "from", "yesterday"), 400, "VALIDATION_FAILED");
        problem(export(member(ada), "accountId", "not-a-uuid"), 400, "MALFORMED_REQUEST");
    }

    @Test
    void exportMyTrades_withoutJournalUse_isForbidden() throws Exception {
        export(unverified(ada)).andExpect(status().isForbidden());
        export(null).andExpect(status().isUnauthorized());
    }

    @Test
    void exportMyTrades_administratorToken_exportsOnlyItsOwnTrades() throws Exception {
        var adasBook = book(ada);
        var adas = trade(ada, adasBook, 0, true);
        var bobs = trade(bob, book(bob), 0, true);

        var csv = body(export(administrator(bob)).andExpect(status().isOk()));
        var byAccount =
                body(export(administrator(bob), "accountId", adasBook.account().toString())
                        .andExpect(status().isOk()));

        assertThat(records(csv)).hasSize(1).first().asString().startsWith(bobs.toString());
        assertThat(csv).doesNotContain(adas.toString());
        assertThat(records(byAccount)).isEmpty();
    }

    @Test
    void exportMyTrades_unknownAccount_writesTheHeaderOnly() throws Exception {
        trade(ada, book(ada), 0, true);

        var records = records(body(
                export(member(ada), "accountId", UUID.randomUUID().toString()).andExpect(status().isOk())));

        assertThat(records).isEmpty();
    }

    @Test
    void exportMyTrades_moreThanMaxRows_isRefusedBeforeWriting() throws Exception {
        var book = book(ada);
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO journal.trades (id, created_at, updated_at, created_by, updated_by, user_id, account_id,"
                        + " instrument_id, direction, status)"
                        + " SELECT gen_random_uuid(), ?, ?, 'test', 'test', ?, ?, ?, 'LONG', 'CANCELLED'"
                        + " FROM generate_series(1, 20001)",
                now,
                now,
                ada,
                book.account(),
                book.instrument());

        var result = export(member(ada), "status", "CANCELLED");

        problem(result, 400, "EXPORT_TOO_LARGE");
        result.andExpect(header().doesNotExist("Content-Disposition"));
    }

    private static String today() {
        return java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString();
    }
}
