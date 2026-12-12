package com.edgefromzero.journal.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.journal.JournalIntegrationTest;
import com.edgefromzero.journal.analytics.AnalyticsFixture.FixtureTrade;
import com.edgefromzero.journal.analytics.application.TradeAnalytics;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * JRN-10 against PostgreSQL: the fixture of {@link AnalyticsFixture} entered through the API (partial exits, Setups,
 * Mistakes with costs, the Member's time zone in the profile) gives the hand-computed figures; several accounts with two
 * currencies; the filter; the validation, forbidden and too-many cases; another Member's Trades never counted, also for
 * an Administrator's token.
 */
class AnalyticsIT extends JournalIntegrationTest {

    private static final String ANALYTICS = "/api/v1/journal/analytics";
    private static final String TRADES = "/api/v1/journal/trades";

    private record Book(UUID account, Map<String, UUID> instruments) {}

    private Book book(UUID owner, String currency) throws Exception {
        var account = mapper.createObjectNode()
                .put("name", currency + " " + suffix)
                .put("platform", "MT5")
                .put("kind", "DEMO")
                .put("currency", currency)
                .put("serverUtcOffsetMinutes", 0)
                .put("startingBalance", "1000");
        var accountId = id(read(
                send(post("/api/v1/journal/accounts"), member(owner), account).andExpect(status().isCreated())));
        var page = read(send(get("/api/v1/journal/instruments").param("size", "100"), member(owner), null)
                .andExpect(status().isOk()));
        var instruments = new HashMap<String, UUID>();
        page.get("items").forEach(item -> instruments.put(item.get("symbol").asText(), id(item)));
        return new Book(accountId, instruments);
    }

    private UUID setup(UUID owner, String name) throws Exception {
        var body = mapper.createObjectNode().put("name", name).put("description", "Fixture setup");
        body.putArray("timeframes").add("H1");
        body.putArray("rules");
        body.putArray("confluences");
        return id(read(send(post("/api/v1/journal/setups"), member(owner), body).andExpect(status().isCreated())));
    }

    /** The Mistake of that name: a default (FOMO entry, Oversized) or created. */
    private UUID mistake(UUID owner, AnalyticsFixture.FixtureMistake mistake) throws Exception {
        var list =
                read(send(get("/api/v1/journal/mistakes"), member(owner), null).andExpect(status().isOk()));
        for (var item : list) {
            if (item.get("name").asText().equals(mistake.name())) {
                return id(item);
            }
        }
        var body = mapper.createObjectNode().put("group", mistake.group()).put("name", mistake.name());
        return id(
                read(send(post("/api/v1/journal/mistakes"), member(owner), body).andExpect(status().isCreated())));
    }

    /**
     * The fixture Trade, LONG, size 1, entry and initial SL one R apart (XAUUSD 2000/1990, EURUSD 1.1/1.09), the exit
     * priced at its R and carrying its net as its result; two half exits for a partial one.
     */
    private ObjectNode body(Book book, FixtureTrade trade, UUID setupId) {
        var gold = trade.symbol().equals("XAUUSD");
        var entry = new BigDecimal(gold ? "2000.00" : "1.10000");
        var oneR = new BigDecimal(gold ? "10" : "0.01");
        var body = mapper.createObjectNode()
                .put("accountId", book.account().toString())
                .put("instrumentId", book.instruments().get(trade.symbol()).toString())
                .put("direction", "LONG")
                .put("status", "CLOSED")
                .put("commission", "0")
                .put("swap", "0")
                .put("openedAt", trade.openedAt().toString())
                .put("entryPrice", entry.toPlainString())
                .put("size", "1");
        if (setupId != null) {
            body.put("setupId", setupId.toString());
        }
        if (trade.r() != null) {
            body.put("initialSl", entry.subtract(oneR).toPlainString());
        }
        var exits = body.putArray("exits");
        var net = new BigDecimal(trade.net());
        if (trade.partialExits()) {
            // Half at entry + 1 R, half at entry + (2R − 1) R: Σ move × size / one R = R; the net split in proportion.
            var r = new BigDecimal(trade.r());
            var second = r.multiply(BigDecimal.TWO).subtract(BigDecimal.ONE);
            var firstResult = net.divide(r.multiply(BigDecimal.TWO));
            exits.addObject()
                    .put(
                            "exitedAt",
                            trade.closedAt().minus(Duration.ofMinutes(30)).toString())
                    .put("price", entry.add(oneR).toPlainString())
                    .put("size", "0.5")
                    .put("result", firstResult.toPlainString());
            exits.addObject()
                    .put("exitedAt", trade.closedAt().toString())
                    .put("price", entry.add(oneR.multiply(second)).toPlainString())
                    .put("size", "0.5")
                    .put("result", net.subtract(firstResult).toPlainString());
        } else {
            var r = trade.r() == null ? new BigDecimal("1.5") : new BigDecimal(trade.r());
            exits.addObject()
                    .put("exitedAt", trade.closedAt().toString())
                    .put("price", entry.add(oneR.multiply(r)).toPlainString())
                    .put("size", "1")
                    .put("result", trade.net());
        }
        body.putArray("tags");
        return body;
    }

    /** The fixture entered for {@code owner} on a USD account; answers the Trade ids by fixture name. */
    private Map<String, UUID> enterFixture(UUID owner, Book book) throws Exception {
        var setups = Map.of("Breakout", setup(owner, "Breakout"), "Pullback", setup(owner, "Pullback"));
        var ids = new HashMap<String, UUID>();
        for (var trade : AnalyticsFixture.TRADES) {
            var setupId = trade.setup() == null ? null : setups.get(trade.setup());
            var created = read(send(post(TRADES), member(owner), body(book, trade, setupId))
                    .andExpect(status().isCreated()));
            assertThat(new BigDecimal(created.get("netResult").asText())).isEqualByComparingTo(trade.net());
            if (trade.r() != null) {
                assertThat(new BigDecimal(created.get("rMultiple").asText())).isEqualByComparingTo(trade.r());
            }
            ids.put(trade.name(), id(created));
            if (!trade.mistakes().isEmpty()) {
                var items = mapper.createObjectNode();
                var array = items.putArray("items");
                for (var m : trade.mistakes()) {
                    var item =
                            array.addObject().put("mistakeId", mistake(owner, m).toString());
                    if (m.costR() != null) {
                        item.put("costR", m.costR());
                    }
                }
                send(put(TRADES + "/" + id(created) + "/mistakes"), member(owner), items)
                        .andExpect(status().isOk());
            }
        }
        return ids;
    }

    /** A profile for {@code owner} in the fixture's zone, as identity keeps it ({@code MemberTimeZones}). */
    private void profileInFixtureZone(UUID owner) {
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email,"
                        + " handle, display_name, status, email_verified_at, trust_level, time_zone)"
                        + " VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, 'Ana', 'ACTIVE', ?, 0, ?)",
                owner,
                now,
                now,
                "analytics-" + suffix + "@example.com",
                "an_" + suffix,
                now,
                AnalyticsFixture.ZONE.getId());
    }

    private JsonNode analytics(String token, String... params) throws Exception {
        var request = get(ANALYTICS);
        for (var i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        return read(send(request, token, null).andExpect(status().isOk()));
    }

    private static String text(JsonNode node, String field) {
        var value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private static List<List<String>> rows(JsonNode array) {
        var rows = new ArrayList<List<String>>();
        array.forEach(row -> rows.add(Arrays.asList(
                row.get("label").asText(),
                row.get("tradeCount").asText(),
                row.get("wins").asText(),
                row.get("losses").asText(),
                text(row, "winRate"),
                text(row, "expectancyR"),
                text(row, "totalR"),
                text(row, "netResult"))));
        return rows;
    }

    @Test
    void getMyAnalytics_fixtureThroughTheApi_matchesTheHandComputedFigures() throws Exception {
        profileInFixtureZone(ada);
        var book = book(ada, "USD");
        var ids = enterFixture(ada, book);

        var result = send(get(ANALYTICS).param("accountId", book.account().toString()), member(ada), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"));
        var body = read(result);

        assertThat(body.get("tradeCount").asInt()).isEqualTo(12);
        assertThat(body.get("wins").asInt()).isEqualTo(6);
        assertThat(body.get("losses").asInt()).isEqualTo(5);
        assertThat(body.get("breakevens").asInt()).isEqualTo(1);
        assertThat(text(body, "winRate")).isEqualTo("0.5455");
        assertThat(text(body, "avgWinR")).isEqualTo("1.4500");
        assertThat(text(body, "avgLossR")).isEqualTo("-0.7500");
        assertThat(text(body, "expectancyR")).isEqualTo("0.3182");
        assertThat(text(body, "expectancyMoney")).isEqualTo("41.6667");
        assertThat(text(body, "netResult")).isEqualTo("500.0000");
        assertThat(text(body, "currency")).isEqualTo("USD");
        assertThat(body.get("mixedCurrencies").asBoolean()).isFalse();
        assertThat(text(body, "profitFactor")).isEqualTo("2.3333");
        assertThat(text(body, "maxDrawdownR")).isEqualTo("2.5000");
        assertThat(text(body, "maxDrawdownMoney")).isEqualTo("200.0000");
        assertThat(body.get("longestWinStreak").asInt()).isEqualTo(2);
        assertThat(body.get("longestLossStreak").asInt()).isEqualTo(2);
        assertThat(body.get("tradesWithoutR").asInt()).isEqualTo(1);
        assertThat(rows(body.get("bySetup"))).containsExactlyElementsOf(AnalyticsFixture.BY_SETUP);
        assertThat(rows(body.get("byInstrument"))).containsExactlyElementsOf(AnalyticsFixture.BY_INSTRUMENT);
        assertThat(rows(body.get("byWeekday"))).containsExactlyElementsOf(AnalyticsFixture.BY_WEEKDAY);
        var hours = rows(body.get("byHour"));
        assertThat(hours).hasSize(24);
        AnalyticsFixture.BY_HOUR.forEach(
                (hour, row) -> assertThat(hours.get(hour)).isEqualTo(row));
        var mistakes = new ArrayList<List<String>>();
        body.get("byMistake")
                .forEach(row -> mistakes.add(Arrays.asList(
                        row.get("name").asText(),
                        row.get("group").asText(),
                        row.get("count").asText(),
                        text(row, "totalCostR"))));
        assertThat(mistakes).containsExactlyElementsOf(AnalyticsFixture.BY_MISTAKE);
        var curve = new ArrayList<List<String>>();
        body.get("equityCurveR")
                .forEach(point -> curve.add(List.of(
                        point.get("tradeId").asText(), point.get("cumulativeR").asText())));
        assertThat(curve)
                .containsExactlyElementsOf(AnalyticsFixture.EQUITY_CURVE.stream()
                        .map(p -> List.of(ids.get(p.get(0)).toString(), p.get(1)))
                        .toList());

        // The filter: one Setup, a date range, a status other than CLOSED.
        var breakout = analytics(
                member(ada), "setupId", body.get("bySetup").get(0).get("key").asText());
        assertThat(breakout.get("tradeCount").asInt()).isEqualTo(5);
        var firstWeek = analytics(member(ada), "from", "2026-11-02T00:00:00Z", "to", "2026-11-07T00:00:00Z");
        assertThat(firstWeek.get("tradeCount").asInt()).isEqualTo(9);
        assertThat(analytics(member(ada), "status", "OPEN").get("tradeCount").asInt())
                .isZero();
    }

    @Test
    void getMyAnalytics_severalAccountsInTwoCurrencies_leavesMoneyOut() throws Exception {
        var usd = book(ada, "USD");
        var eur = book(ada, "EUR");
        var win = AnalyticsFixture.TRADES.get(0);
        var loss = AnalyticsFixture.TRADES.get(1);
        send(post(TRADES), member(ada), body(usd, win, null)).andExpect(status().isCreated());
        send(post(TRADES), member(ada), body(eur, loss, null)).andExpect(status().isCreated());

        var both = analytics(
                member(ada),
                "accountId",
                usd.account().toString(),
                "accountId",
                eur.account().toString());
        var usdOnly = analytics(member(ada), "accountId", usd.account().toString());

        assertThat(both.get("tradeCount").asInt()).isEqualTo(2);
        assertThat(both.get("mixedCurrencies").asBoolean()).isTrue();
        assertThat(text(both, "netResult")).isNull();
        assertThat(text(both, "currency")).isNull();
        assertThat(text(both, "maxDrawdownMoney")).isNull();
        assertThat(text(both, "expectancyR")).isEqualTo("0.2500");
        assertThat(usdOnly.get("tradeCount").asInt()).isEqualTo(1);
        assertThat(text(usdOnly, "netResult")).isEqualTo("100.0000");
    }

    @Test
    void getMyAnalytics_anotherMembersTrades_neverCountedAlsoForAnAdministrator() throws Exception {
        var adaBook = book(ada, "USD");
        var bobBook = book(bob, "USD");
        send(post(TRADES), member(ada), body(adaBook, AnalyticsFixture.TRADES.get(0), null))
                .andExpect(status().isCreated());
        send(post(TRADES), member(bob), body(bobBook, AnalyticsFixture.TRADES.get(1), null))
                .andExpect(status().isCreated());

        var mine = analytics(member(ada));
        var withBobsAccount =
                analytics(member(ada), "accountId", bobBook.account().toString());
        var asAdministrator =
                analytics(administrator(bob), "accountId", adaBook.account().toString());

        assertThat(mine.get("tradeCount").asInt()).isEqualTo(1);
        assertThat(text(mine, "netResult")).isEqualTo("100.0000");
        assertThat(withBobsAccount.get("tradeCount").asInt()).isZero();
        assertThat(asAdministrator.get("tradeCount").asInt()).isZero();
        assertThat(analytics(administrator(bob)).get("tradeCount").asInt()).isEqualTo(1);
    }

    @Test
    void getMyAnalytics_invalidFilter_isValidationFailed() throws Exception {
        send(
                        get(ANALYTICS).param("from", "2026-11-09T00:00:00Z").param("to", "2026-11-02T00:00:00Z"),
                        member(ada),
                        null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(get(ANALYTICS).param("status", "WON"), member(ada), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(get(ANALYTICS).param("from", "yesterday"), member(ada), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void getMyAnalytics_withoutJournalUse_isForbidden() throws Exception {
        send(get(ANALYTICS), unverified(ada), null).andExpect(status().isForbidden());
        send(get(ANALYTICS), null, null).andExpect(status().isUnauthorized());
    }

    @Test
    void getMyAnalytics_moreThanTheLimit_isTooManyTradesUntilNarrowed() throws Exception {
        var book = book(ada, "USD");
        var start = Instant.parse("2020-01-01T00:00:00Z");
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO journal.trades (id, created_at, updated_at, created_by, updated_by, user_id, account_id,"
                        + " instrument_id, direction, status, opened_at, closed_at, entry_price, size, gross_result,"
                        + " net_result) SELECT gen_random_uuid(), ?, ?, 'it', 'it', ?, ?, ?, 'LONG', 'CLOSED',"
                        + " ?::timestamptz + g * interval '1 minute', ?::timestamptz + g * interval '1 minute' +"
                        + " interval '30 seconds', 2000, 1, 1, 1 FROM generate_series(1, ?) g",
                now,
                now,
                ada,
                book.account(),
                book.instruments().get("XAUUSD"),
                Timestamp.from(start),
                Timestamp.from(start),
                TradeAnalytics.MAX_TRADES + 1);

        send(get(ANALYTICS), member(ada), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ANALYTICS_TOO_MANY_TRADES"));
        var narrowed =
                analytics(member(ada), "to", start.plus(Duration.ofMinutes(101)).toString());
        assertThat(narrowed.get("tradeCount").asInt()).isEqualTo(100);
        assertThat(text(narrowed, "netResult")).isEqualTo("100.0000");
    }
}
