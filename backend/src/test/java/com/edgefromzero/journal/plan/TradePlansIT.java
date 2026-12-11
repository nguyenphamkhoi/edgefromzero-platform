package com.edgefromzero.journal.plan;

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
import com.edgefromzero.journal.plan.application.ExportedTradePlan;
import com.edgefromzero.journal.settings.application.JournalSettingsView;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/**
 * JRN-05 against PostgreSQL: the Plan's GET and PUT and the journal settings, each endpoint's success, validation,
 * forbidden, another member's Trade (404, also for an Administrator), not found and conflict; the require-plan check on
 * opening and on creating an open Trade; the data export and the account deletion.
 */
class TradePlansIT extends JournalIntegrationTest {

    private static final String TRADES = "/api/v1/journal/trades";
    private static final String SETTINGS = "/api/v1/journal/settings";

    @Autowired
    private InProcessEvents events;

    @Autowired
    private JournalDataExporter exporter;

    private record Book(UUID account, UUID instrument) {}

    private Book book(UUID owner) throws Exception {
        var account = mapper.createObjectNode()
                .put("name", "Main " + suffix)
                .put("platform", "MT5")
                .put("kind", "DEMO")
                .put("currency", "USD")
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

    private JsonNode setup(UUID owner, String name, boolean active) throws Exception {
        var body = mapper.createObjectNode().put("name", name + " " + suffix);
        body.putArray("timeframes").add("H1");
        body.putArray("rules").add("Trend on H4");
        body.putArray("confluences").add("Session open").add("Liquidity sweep");
        var setup =
                read(send(post("/api/v1/journal/setups"), member(owner), body).andExpect(status().isCreated()));
        if (!active) {
            body.put("active", false).put("version", setup.get("version").asLong());
            send(put("/api/v1/journal/setups/" + id(setup)), member(owner), body)
                    .andExpect(status().isOk());
        }
        return setup;
    }

    private ObjectNode trade(Book book, String status) {
        var body = mapper.createObjectNode()
                .put("accountId", book.account().toString())
                .put("instrumentId", book.instrument().toString())
                .put("direction", "LONG")
                .put("status", status)
                .put("commission", "0")
                .put("swap", "0");
        body.putArray("exits");
        body.putArray("tags");
        if (status.equals("PLANNED")) {
            body.putObject("planned")
                    .put("entry", "2000.00")
                    .put("sl", "1990.00")
                    .put("size", "1");
        } else {
            body.put("openedAt", "2026-12-01T08:00:00Z")
                    .put("entryPrice", "2000.00")
                    .put("size", "1")
                    .put("initialSl", "1990.00");
        }
        return body;
    }

    private JsonNode created(UUID owner, ObjectNode body) throws Exception {
        return read(send(post(TRADES), member(owner), body).andExpect(status().isCreated()));
    }

    /** A complete Plan's fields (without the Setup). */
    private ObjectNode fields() {
        var plan = mapper.createObjectNode()
                .put("thesis", "  Sweep of the Asian low, then a break  ")
                .put("htfContext", "H4 uptrend")
                .put("rationale", "Entry at the retest, SL under the sweep, TP at the high")
                .put("invalidation", "A close below 1990")
                .put("confidence", 4)
                .put("emotionBeforeIntensity", 2);
        plan.putArray("confluences").add("Session open").add("Own idea").add("session open");
        plan.putArray("emotionsBefore").add("CALM").add("FOCUSED");
        plan.putArray("checklist")
                .add(mapper.createObjectNode()
                        .put("itemKey", "rule:x:1")
                        .put("itemText", "Trend on H4")
                        .put("answer", "YES"))
                .add(mapper.createObjectNode()
                        .put("itemKey", "avoid:y")
                        .put("itemText", "Avoid: Moving the SL")
                        .put("answer", "NA"));
        return plan;
    }

    private ObjectNode planBody(JsonNode setup) {
        var plan = fields();
        if (setup == null) {
            plan.putNull("setupId");
        } else {
            plan.put("setupId", id(setup).toString());
        }
        return plan;
    }

    private String plan(JsonNode trade) {
        return TRADES + "/" + id(trade) + "/plan";
    }

    private ResultActions code(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    private ObjectNode openBody(JsonNode trade) {
        return mapper.createObjectNode()
                .put("version", trade.get("version").asLong())
                .put("openedAt", "2026-12-01T08:00:00Z")
                .put("entryPrice", "2001.00")
                .put("size", "1");
    }

    private void requirePlan(UUID owner) throws Exception {
        var body = mapper.createObjectNode()
                .put("requirePlan", true)
                .put("minutesAfterLoss", 30)
                .put("maxTradesPerDay", 3);
        send(put(SETTINGS), member(owner), body).andExpect(status().isOk());
    }

    // --- GET /api/v1/journal/trades/{id}/plan

    @Test
    void getTradePlan_noneWritten_answersEmptyFieldsAndTheTradesSetup() throws Exception {
        var setup = setup(ada, "Breakout", true);
        var trade = created(
                ada, trade(book(ada), "PLANNED").put("setupId", id(setup).toString()));

        var plan = read(send(get(plan(trade)), member(ada), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store")));

        assertThat(plan.get("setupId").asText()).isEqualTo(id(setup).toString());
        assertThat(plan.get("thesis").isNull()).isTrue();
        assertThat(plan.get("confluences")).isEmpty();
        assertThat(plan.get("emotionsBefore")).isEmpty();
        assertThat(plan.get("checklist")).isEmpty();
        assertThat(plan.get("complete").asBoolean()).isFalse();
    }

    @Test
    void getTradePlan_anotherMembersOrUnknownTrade_isNotFoundAlsoForAnAdministrator() throws Exception {
        var trade = created(ada, trade(book(ada), "OPEN"));

        code(send(get(plan(trade)), member(bob), null), 404, "TRADE_NOT_FOUND");
        code(send(get(plan(trade)), administrator(bob), null), 404, "TRADE_NOT_FOUND");
        code(send(get(TRADES + "/" + UUID.randomUUID() + "/plan"), member(ada), null), 404, "TRADE_NOT_FOUND");
        send(get(plan(trade)), unverified(ada), null).andExpect(status().isForbidden());
    }

    // --- PUT /api/v1/journal/trades/{id}/plan

    @Test
    void saveTradePlan_closedTrade_storesThePlanAndAnswersAsGetDoes() throws Exception {
        var setup = setup(ada, "Breakout", true);
        var body = trade(book(ada), "CLOSED").put("setupId", id(setup).toString());
        body.withArray("exits")
                .addObject()
                .put("exitedAt", "2026-12-01T09:00:00Z")
                .put("price", "2010")
                .put("size", "1");
        var trade = created(ada, body);

        var saved = read(send(put(plan(trade)), member(ada), planBody(setup))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store")));

        assertThat(saved.get("thesis").asText()).isEqualTo("Sweep of the Asian low, then a break");
        assertThat(saved.get("confluences")).extracting(JsonNode::asText).containsExactly("Session open", "Own idea");
        assertThat(saved.get("emotionsBefore")).extracting(JsonNode::asText).containsExactly("CALM", "FOCUSED");
        assertThat(saved.get("checklist"))
                .extracting(i -> i.get("itemKey").asText())
                .containsExactly("rule:x:1", "avoid:y");
        assertThat(saved.get("complete").asBoolean()).isTrue();
        assertThat(read(send(get(plan(trade)), member(ada), null))).isEqualTo(saved);
        // the Trade did not change: same Setup, same version
        var stored = read(send(get(TRADES + "/" + id(trade)), member(ada), null));
        assertThat(stored.get("version").asLong())
                .isEqualTo(trade.get("version").asLong());
    }

    @Test
    void saveTradePlan_twice_replacesThePlanAndItsAnswersAsAWhole() throws Exception {
        var trade = created(ada, trade(book(ada), "OPEN"));
        send(put(plan(trade)), member(ada), planBody(null)).andExpect(status().isOk());
        var second = planBody(null).put("confidence", (Integer) null).put("thesis", " ");
        second.putArray("checklist")
                .add(mapper.createObjectNode()
                        .put("itemKey", "rule:x:2")
                        .put("itemText", "Retest holds")
                        .put("answer", "NO"));
        second.putArray("emotionsBefore");
        second.putNull("emotionBeforeIntensity");

        var saved = read(send(put(plan(trade)), member(ada), second).andExpect(status().isOk()));

        assertThat(saved.get("thesis").isNull()).isTrue();
        assertThat(saved.get("confidence").isNull()).isTrue();
        assertThat(saved.get("complete").asBoolean()).isFalse();
        assertThat(saved.get("checklist"))
                .extracting(i -> i.get("answer").asText())
                .containsExactly("NO");
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.trade_checklist_answers WHERE trade_id = ?",
                        Integer.class,
                        id(trade)))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.trade_plans WHERE trade_id = ?", Integer.class, id(trade)))
                .isEqualTo(1);
    }

    @Test
    void saveTradePlan_otherSetupOrNone_changesTheTradesSetupAndVersion() throws Exception {
        var breakout = setup(ada, "Breakout", true);
        var range = setup(ada, "Range", true);
        var trade = created(
                ada, trade(book(ada), "PLANNED").put("setupId", id(breakout).toString()));

        send(put(plan(trade)), member(ada), planBody(range)).andExpect(status().isOk());
        var moved = read(send(get(TRADES + "/" + id(trade)), member(ada), null));
        assertThat(moved.get("setupId").asText()).isEqualTo(id(range).toString());
        assertThat(moved.get("version").asLong()).isEqualTo(trade.get("version").asLong() + 1);

        var cleared = read(send(put(plan(trade)), member(ada), planBody(null)).andExpect(status().isOk()));
        assertThat(cleared.get("setupId").isNull()).isTrue();
        assertThat(read(send(get(TRADES + "/" + id(trade)), member(ada), null))
                        .get("setupId")
                        .isNull())
                .isTrue();
    }

    @Test
    void saveTradePlan_setupNotFoundRetiredOrAnotherMembers_isRefusedAndStoresNothing() throws Exception {
        var trade = created(ada, trade(book(ada), "PLANNED"));
        var retired = setup(ada, "Old", false);
        var bobs = setup(bob, "Bobs", true);

        code(send(put(plan(trade)), member(ada), planBody(retired)), 409, "SETUP_RETIRED");
        code(send(put(plan(trade)), member(ada), planBody(bobs)), 404, "SETUP_NOT_FOUND");
        code(
                send(
                        put(plan(trade)),
                        member(ada),
                        planBody(null).put("setupId", UUID.randomUUID().toString())),
                404,
                "SETUP_NOT_FOUND");
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.trade_plans WHERE trade_id = ?", Integer.class, id(trade)))
                .isZero();
    }

    @Test
    void saveTradePlan_retiredSetupAlreadyOnTheTrade_stays() throws Exception {
        var setup = setup(ada, "Breakout", true);
        var trade = created(
                ada, trade(book(ada), "PLANNED").put("setupId", id(setup).toString()));
        var body = mapper.createObjectNode()
                .put("name", setup.get("name").asText())
                .put("active", false)
                .put("version", setup.get("version").asLong());
        body.putArray("timeframes").add("H1");
        body.putArray("rules");
        body.putArray("confluences");
        send(put("/api/v1/journal/setups/" + id(setup)), member(ada), body).andExpect(status().isOk());

        send(put(plan(trade)), member(ada), planBody(setup)).andExpect(status().isOk());
    }

    @Test
    void saveTradePlan_brokenFields_isValidationFailed() throws Exception {
        var trade = created(ada, trade(book(ada), "OPEN"));
        var tooManyConfluences = planBody(null);
        var confluences = tooManyConfluences.putArray("confluences");
        for (var i = 0; i < 21; i++) {
            confluences.add("Item " + i);
        }
        var tooManyAnswers = planBody(null);
        var checklist = tooManyAnswers.putArray("checklist");
        for (var i = 0; i < 41; i++) {
            checklist.add(mapper.createObjectNode()
                    .put("itemKey", "k" + i)
                    .put("itemText", "Item")
                    .put("answer", "YES"));
        }
        var repeatedKey = planBody(null);
        repeatedKey
                .withArray("checklist")
                .add(repeatedKey.withArray("checklist").get(0).deepCopy());
        for (var body : List.of(
                planBody(null).put("thesis", "x".repeat(2001)),
                planBody(null).put("confidence", 6),
                planBody(null).put("confidence", 0),
                planBody(null).putNull("emotionBeforeIntensity"),
                planBody(null).put("emotionBeforeIntensity", 6),
                (ObjectNode) planBody(null)
                        .set("emotionsBefore", mapper.createArrayNode().add("HAPPY")),
                (ObjectNode) planBody(null)
                        .set(
                                "emotionsBefore",
                                mapper.createArrayNode().add("CALM").add("CALM")),
                (ObjectNode) planBody(null)
                        .set("confluences", mapper.createArrayNode().add("x".repeat(101))),
                (ObjectNode) planBody(null)
                        .set("confluences", mapper.createArrayNode().add(" ")),
                tooManyConfluences,
                tooManyAnswers,
                repeatedKey,
                planBody(null).putNull("checklist"))) {
            code(send(put(plan(trade)), member(ada), body), 400, "VALIDATION_FAILED");
        }
        var badAnswer = planBody(null);
        ((ObjectNode) badAnswer.withArray("checklist").get(0)).put("answer", "MAYBE");
        code(send(put(plan(trade)), member(ada), badAnswer), 400, "VALIDATION_FAILED");
        var noEmotionWithIntensity = planBody(null);
        noEmotionWithIntensity.putArray("emotionsBefore");
        code(send(put(plan(trade)), member(ada), noEmotionWithIntensity), 400, "VALIDATION_FAILED");
    }

    @Test
    void saveTradePlan_anotherMembersTrade_isNotFoundAlsoForAnAdministrator() throws Exception {
        var trade = created(ada, trade(book(ada), "OPEN"));

        code(send(put(plan(trade)), member(bob), planBody(null)), 404, "TRADE_NOT_FOUND");
        code(send(put(plan(trade)), administrator(bob), planBody(null)), 404, "TRADE_NOT_FOUND");
        code(
                send(put(TRADES + "/" + UUID.randomUUID() + "/plan"), member(ada), planBody(null)),
                404,
                "TRADE_NOT_FOUND");
        send(put(plan(trade)), unverified(ada), planBody(null)).andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.trade_plans WHERE trade_id = ?", Integer.class, id(trade)))
                .isZero();
    }

    @Test
    void deleteTrade_takesItsPlanAndAnswers() throws Exception {
        var trade = created(ada, trade(book(ada), "OPEN"));
        send(put(plan(trade)), member(ada), planBody(null)).andExpect(status().isOk());

        send(delete(TRADES + "/" + id(trade)), member(ada), null).andExpect(status().isNoContent());

        for (var table : List.of("trade_plans", "trade_checklist_answers")) {
            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM journal." + table + " WHERE trade_id = ?", Integer.class, id(trade)))
                    .as(table)
                    .isZero();
        }
    }

    // --- The require-plan check (decision 16)

    @Test
    void openTrade_planRequired_needsACompletePlan() throws Exception {
        requirePlan(ada);
        var trade = created(ada, trade(book(ada), "PLANNED"));

        code(send(post(TRADES + "/" + id(trade) + "/open"), member(ada), openBody(trade)), 409, "TRADE_PLAN_REQUIRED");
        send(put(plan(trade)), member(ada), planBody(null).putNull("invalidation"))
                .andExpect(status().isOk());
        code(send(post(TRADES + "/" + id(trade) + "/open"), member(ada), openBody(trade)), 409, "TRADE_PLAN_REQUIRED");
        assertThat(read(send(get(TRADES + "/" + id(trade)), member(ada), null))
                        .get("status")
                        .asText())
                .isEqualTo("PLANNED");

        send(put(plan(trade)), member(ada), planBody(null)).andExpect(status().isOk());
        var opened = read(send(post(TRADES + "/" + id(trade) + "/open"), member(ada), openBody(trade))
                .andExpect(status().isOk()));

        assertThat(opened.get("status").asText()).isEqualTo("OPEN");
    }

    @Test
    void openTrade_settingOff_needsNoPlan() throws Exception {
        var trade = created(ada, trade(book(ada), "PLANNED"));

        send(post(TRADES + "/" + id(trade) + "/open"), member(ada), openBody(trade))
                .andExpect(status().isOk());
    }

    @Test
    void createTrade_openWithPlanRequired_takesTheCompletePlanInTheSameRequest() throws Exception {
        requirePlan(ada);
        var book = book(ada);
        var incomplete = trade(book, "OPEN");
        incomplete.set("plan", fields().putNull("confidence"));

        code(send(post(TRADES), member(ada), trade(book, "OPEN")), 409, "TRADE_PLAN_REQUIRED");
        code(send(post(TRADES), member(ada), incomplete), 409, "TRADE_PLAN_REQUIRED");
        var invalid = trade(book, "OPEN");
        invalid.set("plan", fields().put("confidence", 7));
        code(send(post(TRADES), member(ada), invalid), 400, "VALIDATION_FAILED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM journal.trades WHERE user_id = ?", Integer.class, ada))
                .isZero();

        var withPlan = trade(book, "OPEN");
        withPlan.set("plan", fields());
        var trade = created(ada, withPlan);

        assertThat(trade.get("status").asText()).isEqualTo("OPEN");
        var plan = read(send(get(plan(trade)), member(ada), null));
        assertThat(plan.get("complete").asBoolean()).isTrue();
        assertThat(plan.get("checklist")).hasSize(2);
    }

    @Test
    void createTrade_closedOrPlannedWithPlanRequired_isExempt() throws Exception {
        requirePlan(ada);
        var book = book(ada);
        var closed = trade(book, "CLOSED");
        closed.withArray("exits")
                .addObject()
                .put("exitedAt", "2026-12-01T09:00:00Z")
                .put("price", "2010")
                .put("size", "1");

        created(ada, closed);
        var planned = trade(book, "PLANNED");
        planned.set("plan", fields().putNull("thesis"));
        var trade = created(ada, planned);

        assertThat(read(send(get(plan(trade)), member(ada), null)).get("thesis").isNull())
                .isTrue();
    }

    // --- GET and PUT /api/v1/journal/settings

    @Test
    void getJournalSettings_nothingSaved_answersTheDefaults() throws Exception {
        send(get(SETTINGS), member(ada), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(jsonPath("$.requirePlan").value(false))
                .andExpect(jsonPath("$.minutesAfterLoss").value(30))
                .andExpect(jsonPath("$.maxTradesPerDay").value(3));
    }

    @Test
    void saveJournalSettings_storesTheMembersOwnRowOnly() throws Exception {
        var body = mapper.createObjectNode()
                .put("requirePlan", true)
                .put("minutesAfterLoss", 0)
                .put("maxTradesPerDay", 100);

        send(put(SETTINGS), member(ada), body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requirePlan").value(true))
                .andExpect(jsonPath("$.minutesAfterLoss").value(0));
        send(put(SETTINGS), member(ada), body.put("minutesAfterLoss", 1440)).andExpect(status().isOk());

        send(get(SETTINGS), member(ada), null)
                .andExpect(jsonPath("$.minutesAfterLoss").value(1440))
                .andExpect(jsonPath("$.maxTradesPerDay").value(100));
        send(get(SETTINGS), administrator(bob), null)
                .andExpect(jsonPath("$.requirePlan").value(false));
    }

    @Test
    void saveJournalSettings_outOfRangeOrMissing_isValidationFailed() throws Exception {
        var valid = mapper.createObjectNode()
                .put("requirePlan", true)
                .put("minutesAfterLoss", 30)
                .put("maxTradesPerDay", 3);
        for (var body : List.of(
                valid.deepCopy().put("minutesAfterLoss", -1),
                valid.deepCopy().put("minutesAfterLoss", 1441),
                valid.deepCopy().put("maxTradesPerDay", 101),
                valid.deepCopy().put("maxTradesPerDay", -1),
                valid.deepCopy().putNull("requirePlan"))) {
            code(send(put(SETTINGS), member(ada), body), 400, "VALIDATION_FAILED");
        }
        send(get(SETTINGS), member(ada), null)
                .andExpect(jsonPath("$.requirePlan").value(false));
        send(get(SETTINGS), unverified(ada), null).andExpect(status().isForbidden());
        send(put(SETTINGS), unverified(ada), valid).andExpect(status().isForbidden());
        send(get(SETTINGS), null, null).andExpect(status().isUnauthorized());
    }

    // --- Data export and account deletion (decision 32)

    @SuppressWarnings("unchecked")
    @Test
    void exportAndAccountDeletion_coverTheOwnersPlansAnswersAndSettings() throws Exception {
        requirePlan(ada);
        var adas = created(ada, trade(book(ada), "PLANNED"));
        send(put(plan(adas)), member(ada), planBody(null)).andExpect(status().isOk());
        var bobs = created(bob, trade(book(bob), "PLANNED"));
        send(put(plan(bobs)), member(bob), planBody(null)).andExpect(status().isOk());
        requirePlan(bob);

        var data = (Map<String, Object>) exporter.export(ada).data();
        assertThat((List<ExportedTradePlan>) data.get("plans")).singleElement().satisfies(plan -> {
            assertThat(plan.tradeId()).isEqualTo(id(adas));
            assertThat(plan.invalidation()).isEqualTo("A close below 1990");
            assertThat(plan.checklist()).hasSize(2);
        });
        assertThat(data.get("settings")).isEqualTo(new JournalSettingsView(true, 30, 3));

        var payload = mapper.createObjectNode().put("userId", ada.toString());
        var event =
                new EventEnvelope(UUID.randomUUID(), "identity.user.deleted", 1, Instant.now(), "identity", payload);
        events.deliverTo(JournalAccountDeletion.NAME, event);
        events.deliverTo(JournalAccountDeletion.NAME, event);

        for (var table : List.of("trade_plans", "trade_checklist_answers", "rule_settings", "trades")) {
            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM journal." + table + " WHERE user_id = ?", Integer.class, ada))
                    .as(table)
                    .isZero();
            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM journal." + table + " WHERE user_id = ?", Integer.class, bob))
                    .as(table)
                    .isPositive();
        }
    }
}
