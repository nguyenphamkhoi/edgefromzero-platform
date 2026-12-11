package com.edgefromzero.journal.rule;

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
import com.edgefromzero.journal.JournalIntegrationTest;
import com.edgefromzero.journal.deletion.infrastructure.JournalAccountDeletion;
import com.edgefromzero.journal.facade.JournalDataExporter;
import com.edgefromzero.journal.rule.application.ExportedRuleAlert;
import com.edgefromzero.journal.rule.domain.Rule;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;

/**
 * JRN-13 against PostgreSQL: the rule check on every new entry (created by hand, opened, imported), the flag, the alert
 * and the outbox row only for a recent entry, no check on an edit; the alert list and summary with their filter, each
 * endpoint's success, validation and forbidden cases, another member's alerts never listed (also for an
 * Administrator); the cascade, the data export and the account deletion.
 */
class RuleAlertsIT extends JournalIntegrationTest {

    private static final String TRADES = "/api/v1/journal/trades";
    private static final String ALERTS = "/api/v1/journal/rule-alerts";
    /** A day ten days back (UTC), so entries on it are older than 24 hours. */
    private static final LocalDate OLD_DAY = LocalDate.now(ZoneOffset.UTC).minusDays(10);

    @Autowired
    private InProcessEvents events;

    @Autowired
    private JournalDataExporter exporter;

    private record Book(UUID account, UUID instrument) {}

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
        for (var item : page.get("items")) {
            if (item.get("symbol").asText().equals("XAUUSD")) {
                return new Book(accountId, id(item));
            }
        }
        throw new AssertionError("No XAUUSD");
    }

    private void settings(UUID owner, int minutesAfterLoss, int maxTradesPerDay) throws Exception {
        var body = mapper.createObjectNode()
                .put("requirePlan", false)
                .put("minutesAfterLoss", minutesAfterLoss)
                .put("maxTradesPerDay", maxTradesPerDay);
        send(put("/api/v1/journal/settings"), member(owner), body).andExpect(status().isOk());
    }

    private ObjectNode open(Book book, Instant openedAt) {
        var body = mapper.createObjectNode()
                .put("accountId", book.account().toString())
                .put("instrumentId", book.instrument().toString())
                .put("direction", "LONG")
                .put("status", "OPEN")
                .put("commission", "0")
                .put("swap", "0")
                .put("openedAt", openedAt.toString())
                .put("entryPrice", "2000.00")
                .put("size", "1")
                .put("initialSl", "1990.00");
        body.putArray("exits");
        body.putArray("tags");
        return body;
    }

    /** A Trade closed at {@code closedAt} at {@code exitPrice} (2000 entry, 1990 SL: 1990 is −1 R, 2010 is +1 R). */
    private ObjectNode closed(Book book, Instant openedAt, Instant closedAt, String exitPrice) {
        var body = open(book, openedAt).put("status", "CLOSED");
        body.withArray("exits")
                .addObject()
                .put("exitedAt", closedAt.toString())
                .put("price", exitPrice)
                .put("size", "1");
        return body;
    }

    private JsonNode created(UUID owner, ObjectNode body) throws Exception {
        return read(send(post(TRADES), member(owner), body).andExpect(status().isCreated()));
    }

    private static Instant at(String time) {
        return OLD_DAY.atTime(LocalTime.parse(time)).toInstant(ZoneOffset.UTC);
    }

    /** {@code time} on the old day as an MT5 report writes it. */
    private static String report(String time) {
        return OLD_DAY.format(DateTimeFormatter.ofPattern("yyyy.MM.dd")) + " " + time;
    }

    private List<Map<String, Object>> outbox(UUID tradeId) {
        return jdbc.queryForList(
                "SELECT event_type, event_version, payload::text AS payload FROM journal.outbox_events"
                        + " WHERE payload ->> 'tradeId' = ?",
                tradeId.toString());
    }

    private List<String> flags(JsonNode trade) {
        var flags = new java.util.ArrayList<String>();
        trade.get("ruleFlags").forEach(flag -> flags.add(flag.asText()));
        return flags;
    }

    // --- the check

    @Test
    void createTrade_recentEntryAfterALoss_flagsWritesTheAlertAndTheEvent() throws Exception {
        var book = book(ada, "USD");
        var now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        created(ada, closed(book, now.minus(Duration.ofMinutes(60)), now.minus(Duration.ofMinutes(30)), "1990.00"));

        var trade = created(ada, open(book, now.minus(Duration.ofMinutes(20))));

        assertThat(flags(trade)).containsExactly("AFTER_LOSS");
        var alert = jdbc.queryForMap(
                "SELECT id, user_id, rule, limit_value FROM journal.rule_alerts WHERE trade_id = ?", id(trade));
        assertThat(alert.get("user_id")).isEqualTo(ada);
        assertThat(alert.get("rule")).isEqualTo("AFTER_LOSS");
        assertThat(alert.get("limit_value")).isEqualTo(30);
        var rows = outbox(id(trade));
        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row.get("event_type")).isEqualTo("journal.rule.breached");
            assertThat(row.get("event_version")).isEqualTo(1);
        });
        var payload = mapper.readTree((String) rows.get(0).get("payload"));
        assertThat(payload.fieldNames())
                .toIterable()
                .containsExactlyInAnyOrder("alertId", "userId", "tradeId", "rule", "limit");
        assertThat(payload.get("alertId").asText()).isEqualTo(alert.get("id").toString());
        assertThat(payload.get("userId").asText()).isEqualTo(ada.toString());
        assertThat(payload.get("rule").asText()).isEqualTo("AFTER_LOSS");
        assertThat(payload.get("limit").asInt()).isEqualTo(30);
        var reread = read(send(get(TRADES + "/" + id(trade)), member(ada), null).andExpect(status().isOk()));
        assertThat(flags(reread)).containsExactly("AFTER_LOSS");
    }

    @Test
    void createTrade_oldEntryAfterALoss_isFlaggedWithoutAnEvent() throws Exception {
        var book = book(ada, "USD");
        created(ada, closed(book, at("09:00:00"), at("10:00:00"), "1990.00"));

        var exactlyThirty = created(ada, open(book, at("10:30:00")));
        var within = created(ada, open(book, at("10:29:00")));

        assertThat(flags(exactlyThirty)).isEmpty();
        assertThat(flags(within)).containsExactly("AFTER_LOSS");
        assertThat(outbox(id(within))).isEmpty();
    }

    @Test
    void openTrade_pastTheDailyLimit_flagsMaxPerDay() throws Exception {
        settings(ada, 0, 1);
        var book = book(ada, "USD");
        created(ada, open(book, at("08:00:00")));
        var planned = mapper.createObjectNode()
                .put("accountId", book.account().toString())
                .put("instrumentId", book.instrument().toString())
                .put("direction", "LONG")
                .put("status", "PLANNED")
                .put("commission", "0")
                .put("swap", "0");
        planned.putObject("planned").put("entry", "2000").put("sl", "1990").put("size", "1");
        planned.putArray("exits");
        planned.putArray("tags");
        var trade = created(ada, planned);
        assertThat(flags(trade)).isEmpty();
        var openBody = mapper.createObjectNode()
                .put("version", trade.get("version").asLong())
                .put("openedAt", at("09:00:00").toString())
                .put("entryPrice", "2001")
                .put("size", "1");

        var opened = read(send(post(TRADES + "/" + id(trade) + "/open"), member(ada), openBody)
                .andExpect(status().isOk()));

        assertThat(flags(opened)).containsExactly("MAX_PER_DAY");
        assertThat(jdbc.queryForObject(
                        "SELECT limit_value FROM journal.rule_alerts WHERE trade_id = ? AND rule = 'MAX_PER_DAY'",
                        Integer.class,
                        id(trade)))
                .isEqualTo(1);
    }

    @Test
    void updateTrade_afterTheSettingsChanged_doesNotCheckAgain() throws Exception {
        var book = book(ada, "USD");
        created(ada, open(book, at("08:00:00")));
        var trade = created(ada, open(book, at("09:00:00")));
        settings(ada, 30, 1);
        var edit =
                open(book, at("09:00:00")).put("version", trade.get("version").asLong());
        edit.remove("status");
        edit.remove("exits");

        var updated =
                read(send(put(TRADES + "/" + id(trade)), member(ada), edit).andExpect(status().isOk()));

        assertThat(flags(updated)).isEmpty();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.rule_alerts WHERE trade_id = ?", Integer.class, id(trade)))
                .isZero();
    }

    @Test
    void import_tradesOfTheSameBatch_countInEntryOrder() throws Exception {
        settings(ada, 30, 2);
        var book = book(ada, "USD");
        var csv = String.join(
                "\n",
                "Position ID;Open Time;Symbol;Type;Volume;Open Price;Stop Loss;Take Profit;Close Time;Close Price;"
                        + "Commission;Swap;Profit",
                "9003;" + report("11:00:00") + ";XAUUSD;buy;1;2000;;;" + report("11:30:00") + ";2001;0;0;10",
                "9001;" + report("10:00:00") + ";XAUUSD;buy;1;2000;;;" + report("10:30:00") + ";1995;0;0;-50",
                "9002;" + report("10:40:00") + ";XAUUSD;buy;1;2000;;;" + report("10:50:00") + ";2001;0;0;10",
                "");
        var request = multipart("/api/v1/journal/accounts/" + book.account() + "/imports")
                .file(new MockMultipartFile(
                        "file", "positions-" + suffix + ".csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8)));
        request.param("dryRun", "false");
        send(request, member(ada), null).andExpect(status().isCreated());

        var rows = jdbc.queryForList(
                "SELECT t.external_position_id AS position, a.rule FROM journal.rule_alerts a JOIN journal.trades t"
                        + " ON t.id = a.trade_id WHERE a.user_id = ? ORDER BY t.external_position_id, a.rule",
                ada);
        assertThat(rows)
                .extracting(row -> row.get("position") + " " + row.get("rule"))
                .containsExactly("9002 AFTER_LOSS", "9003 MAX_PER_DAY");
        assertThat(jdbc.queryForObject(
                        "SELECT rule_flags::text FROM journal.trades WHERE user_id = ? AND external_position_id = '9003'",
                        String.class,
                        ada))
                .isEqualTo("[\"MAX_PER_DAY\"]");
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.outbox_events WHERE event_type = 'journal.rule.breached'"
                                + " AND payload ->> 'userId' = ?",
                        Integer.class,
                        ada.toString()))
                .isZero();
    }

    // --- GET /api/v1/journal/rule-alerts

    @Test
    void listMyRuleAlerts_member_answersTheirAlertsWithOutcomesNewestFirst() throws Exception {
        settings(ada, 30, 2);
        var book = book(ada, "USD");
        created(ada, closed(book, at("09:00:00"), at("10:00:00"), "1990.00"));
        var first = created(ada, closed(book, at("10:05:00"), at("10:20:00"), "2010.00"));
        var second = created(ada, open(book, at("10:10:00")));

        var page = read(send(get(ALERTS), member(ada), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store")));

        assertThat(page.get("total").asLong()).isEqualTo(3);
        var items = page.get("items");
        assertThat(items.get(0).get("trade").get("id").asText())
                .isEqualTo(id(second).toString());
        assertThat(items.get(0).get("rule").asText()).isEqualTo("MAX_PER_DAY");
        var won = items.get(2);
        assertThat(won.get("rule").asText()).isEqualTo("AFTER_LOSS");
        assertThat(won.get("limit").asInt()).isEqualTo(30);
        assertThat(won.get("trade").get("id").asText()).isEqualTo(id(first).toString());
        assertThat(won.get("trade").get("status").asText()).isEqualTo("CLOSED");
        assertThat(won.get("trade").get("rMultiple").asText()).isEqualTo("1");
        assertThat(won.get("trade").get("symbol").asText()).isEqualTo("XAUUSD");
        assertThat(won.get("trade").get("currency").asText()).isEqualTo("USD");
        assertThat(won.get("trade").get("netResult").asText())
                .isEqualTo(first.get("netResult").asText());

        var maxOnly = read(send(get(ALERTS).param("rule", "MAX_PER_DAY"), member(ada), null)
                .andExpect(status().isOk()));
        assertThat(maxOnly.get("total").asLong()).isEqualTo(1);
        var closedOnly = read(
                send(get(ALERTS).param("status", "CLOSED"), member(ada), null).andExpect(status().isOk()));
        assertThat(closedOnly.get("total").asLong()).isEqualTo(1);
    }

    @Test
    void listMyRuleAlerts_anotherMember_neverSeesThemAlsoAsAdministrator() throws Exception {
        var book = book(ada, "USD");
        created(ada, closed(book, at("09:00:00"), at("10:00:00"), "1990.00"));
        created(ada, open(book, at("10:10:00")));

        send(get(ALERTS), member(bob), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
        send(get(ALERTS).param("accountId", book.account().toString()), administrator(bob), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.items").isEmpty());
        send(get(ALERTS + "/summary"), administrator(bob), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].count").value(0))
                .andExpect(jsonPath("$[1].count").value(0));
    }

    @Test
    void listMyRuleAlerts_badParameters_isValidationFailed() throws Exception {
        for (var request : List.of(
                get(ALERTS).param("rule", "LATE"),
                get(ALERTS).param("size", "0"),
                get(ALERTS).param("size", "101"),
                get(ALERTS).param("page", "-1"),
                get(ALERTS).param("from", "yesterday"),
                get(ALERTS + "/summary").param("status", "WON"))) {
            send(request, member(ada), null)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
    }

    @Test
    void listMyRuleAlerts_withoutJournalUse_isForbidden() throws Exception {
        send(get(ALERTS), unverified(ada), null).andExpect(status().isForbidden());
        send(get(ALERTS + "/summary"), unverified(ada), null).andExpect(status().isForbidden());
        send(get(ALERTS), null, null).andExpect(status().isUnauthorized());
    }

    // --- GET /api/v1/journal/rule-alerts/summary

    @Test
    void summariseMyRuleAlerts_outcomes_countsWinsLossesRAndMixedCurrencies() throws Exception {
        settings(ada, 60, 0);
        var usd = book(ada, "USD");
        created(ada, closed(usd, at("09:00:00"), at("10:00:00"), "1990.00"));
        var win = created(ada, closed(usd, at("10:05:00"), at("10:20:00"), "2010.00"));
        created(ada, closed(usd, at("10:10:00"), at("10:30:00"), "1990.00"));
        created(ada, open(usd, at("10:15:00")));

        var summary = read(send(get(ALERTS + "/summary"), member(ada), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store")));

        var afterLoss = summary.get(0);
        assertThat(afterLoss.get("rule").asText()).isEqualTo("AFTER_LOSS");
        assertThat(afterLoss.get("count").asLong()).isEqualTo(3);
        assertThat(afterLoss.get("closedCount").asLong()).isEqualTo(2);
        assertThat(afterLoss.get("wins").asLong()).isEqualTo(1);
        assertThat(afterLoss.get("losses").asLong()).isEqualTo(1);
        assertThat(afterLoss.get("totalR").asText()).isEqualTo("0");
        assertThat(afterLoss.get("currency").asText()).isEqualTo("USD");
        assertThat(afterLoss.get("netResult").isNull()).isFalse();
        assertThat(summary.get(1).get("rule").asText()).isEqualTo("MAX_PER_DAY");
        assertThat(summary.get(1).get("count").asLong()).isZero();
        assertThat(win.get("ruleFlags").get(0).asText()).isEqualTo("AFTER_LOSS");

        var eur = book(ada, "EUR");
        created(ada, closed(eur, at("10:40:00"), at("10:50:00"), "2010.00"));
        var mixed = read(send(get(ALERTS + "/summary"), member(ada), null).andExpect(status().isOk()));
        assertThat(mixed.get(0).get("count").asLong()).isEqualTo(4);
        assertThat(mixed.get(0).get("netResult").isNull()).isTrue();
        assertThat(mixed.get(0).get("currency").isNull()).isTrue();
        var usdOnly = read(
                send(get(ALERTS + "/summary").param("accountId", usd.account().toString()), member(ada), null)
                        .andExpect(status().isOk()));
        assertThat(usdOnly.get(0).get("count").asLong()).isEqualTo(3);
        assertThat(usdOnly.get(0).get("currency").asText()).isEqualTo("USD");
    }

    // --- cascade, export, deletion

    @Test
    void deleteTrade_withAnAlert_deletesTheAlert() throws Exception {
        var book = book(ada, "USD");
        created(ada, closed(book, at("09:00:00"), at("10:00:00"), "1990.00"));
        var trade = created(ada, open(book, at("10:10:00")));

        send(delete(TRADES + "/" + id(trade)), member(ada), null).andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.rule_alerts WHERE trade_id = ?", Integer.class, id(trade)))
                .isZero();
    }

    @SuppressWarnings("unchecked")
    @Test
    void exportAndAccountDeletion_alerts_areExportedThenErased() throws Exception {
        var book = book(ada, "USD");
        created(ada, closed(book, at("09:00:00"), at("10:00:00"), "1990.00"));
        var trade = created(ada, open(book, at("10:10:00")));

        var data = (Map<String, Object>) exporter.export(ada).data();
        assertThat((List<ExportedRuleAlert>) data.get("ruleAlerts"))
                .singleElement()
                .satisfies(alert -> {
                    assertThat(alert.tradeId()).isEqualTo(id(trade));
                    assertThat(alert.rule()).isEqualTo(Rule.AFTER_LOSS);
                    assertThat(alert.limit()).isEqualTo(30);
                });

        var payload = mapper.createObjectNode().put("userId", ada.toString());
        var event =
                new EventEnvelope(UUID.randomUUID(), "identity.user.deleted", 1, Instant.now(), "identity", payload);
        events.deliverTo(JournalAccountDeletion.NAME, event);

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.rule_alerts WHERE user_id = ?", Integer.class, ada))
                .isZero();
    }
}
