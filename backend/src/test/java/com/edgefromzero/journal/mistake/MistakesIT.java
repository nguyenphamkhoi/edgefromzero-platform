package com.edgefromzero.journal.mistake;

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
import com.edgefromzero.journal.mistake.application.ExportedMistake;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/**
 * JRN-09 against PostgreSQL: the default list copied once, every endpoint's success, validation, forbidden or another
 * member's row (404, also for an Administrator), not found and conflict; the merge's row moves and cost sums; the
 * retired rule on Trades; concurrent first reads and replacements; the export and the account deletion.
 */
class MistakesIT extends JournalIntegrationTest {

    private static final String BASE = "/api/v1/journal/mistakes";

    @Autowired
    private InProcessEvents events;

    @Autowired
    private JournalDataExporter exporter;

    // --- helpers

    private JsonNode list(UUID owner, boolean includeRetired) throws Exception {
        return read(send(get(BASE).param("includeRetired", String.valueOf(includeRetired)), member(owner), null)
                .andExpect(status().isOk()));
    }

    private UUID byName(UUID owner, String name) throws Exception {
        for (var item : list(owner, true)) {
            if (item.get("name").asText().equals(name)) {
                return id(item);
            }
        }
        throw new AssertionError("No mistake " + name);
    }

    private ObjectNode body(String group, String name) {
        return mapper.createObjectNode().put("group", group).put("name", name);
    }

    private JsonNode create(UUID owner, String group, String name) throws Exception {
        return read(send(post(BASE), member(owner), body(group, name)).andExpect(status().isCreated()));
    }

    private ResultActions update(UUID id, String token, String group, String name, boolean retired) throws Exception {
        return send(put(BASE + "/" + id), token, body(group, name).put("retired", retired));
    }

    private ResultActions merge(UUID source, String token, UUID target) throws Exception {
        return send(
                post(BASE + "/" + source + "/merge"),
                token,
                mapper.createObjectNode().put("targetId", target.toString()));
    }

    private UUID trade(UUID owner) throws Exception {
        var account = mapper.createObjectNode()
                .put("name", "Main " + UUID.randomUUID().toString().substring(0, 6))
                .put("platform", "MT5")
                .put("kind", "DEMO")
                .put("currency", "USD")
                .put("serverUtcOffsetMinutes", 0)
                .put("startingBalance", "1000");
        var accountId = id(read(
                send(post("/api/v1/journal/accounts"), member(owner), account).andExpect(status().isCreated())));
        UUID instrumentId = null;
        var page = read(send(get("/api/v1/journal/instruments").param("size", "100"), member(owner), null)
                .andExpect(status().isOk()));
        for (var item : page.get("items")) {
            if (item.get("symbol").asText().equals("XAUUSD")) {
                instrumentId = id(item);
            }
        }
        var trade = mapper.createObjectNode()
                .put("accountId", accountId.toString())
                .put("instrumentId", String.valueOf(instrumentId))
                .put("direction", "LONG")
                .put("status", "PLANNED")
                .put("commission", "0")
                .put("swap", "0");
        trade.putArray("exits");
        trade.putArray("tags");
        trade.putObject("planned").put("entry", "2000.00").put("sl", "1990.00").put("size", "1");
        return id(
                read(send(post("/api/v1/journal/trades"), member(owner), trade).andExpect(status().isCreated())));
    }

    private static ObjectNode items(ObjectNode body, Object... idCostPairs) {
        var items = body.putArray("items");
        for (var i = 0; i < idCostPairs.length; i += 2) {
            var item = items.addObject().put("mistakeId", idCostPairs[i].toString());
            if (idCostPairs[i + 1] != null) {
                item.put("costR", idCostPairs[i + 1].toString());
            }
        }
        return body;
    }

    private ResultActions replace(UUID trade, String token, Object... idCostPairs) throws Exception {
        return send(
                put("/api/v1/journal/trades/" + trade + "/mistakes"),
                token,
                items(mapper.createObjectNode(), idCostPairs));
    }

    private BigDecimal cost(UUID trade, UUID mistake) {
        return jdbc.queryForObject(
                "SELECT cost_r FROM journal.trade_mistakes WHERE trade_id = ? AND mistake_id = ?",
                BigDecimal.class,
                trade,
                mistake);
    }

    private int rows(String table, UUID owner) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM journal." + table + " WHERE user_id = ?", Integer.class, owner);
    }

    private static ResultActions code(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    // --- GET /api/v1/journal/mistakes

    @Test
    void listMyMistakes_firstRead_copiesTheDefaultsOnce_byGroupThenName() throws Exception {
        var first = send(get(BASE), member(ada), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"));
        var items = read(first);
        list(ada, false);

        assertThat(items).hasSize(14);
        assertThat(items.get(0).get("group").asText()).isEqualTo("PLAN");
        assertThat(items.get(0).get("name").asText()).isEqualTo("Ignored the higher-timeframe context");
        assertThat(items.get(13).get("group").asText()).isEqualTo("PSYCHOLOGY");
        assertThat(items.get(0).get("isDefault").asBoolean()).isTrue();
        assertThat(items.get(0).get("tradeCount").asLong()).isZero();
        assertThat(items.get(0).get("mergedIntoId").isNull()).isTrue();
        assertThat(rows("mistakes", ada)).isEqualTo(14);
        assertThat(jdbc.queryForObject(
                        "SELECT count(DISTINCT seed_key) FROM journal.mistakes WHERE user_id = ?", Integer.class, ada))
                .isEqualTo(14);
    }

    @Test
    void listMyMistakes_concurrentFirstReads_copyEachDefaultOnce() throws Exception {
        var calls = new ArrayList<Callable<Integer>>();
        for (var i = 0; i < 4; i++) {
            calls.add(() ->
                    send(get(BASE), member(ada), null).andReturn().getResponse().getStatus());
        }

        assertThat(concurrently(calls)).containsOnly(200);
        assertThat(rows("mistakes", ada)).isEqualTo(14);
    }

    @Test
    void listMyMistakes_withoutJournalUse_isForbidden_withoutToken_unauthorized() throws Exception {
        send(get(BASE), unverified(ada), null).andExpect(status().isForbidden());
        send(get(BASE), null, null).andExpect(status().isUnauthorized());
        assertThat(rows("mistakes", ada)).isZero();
    }

    @Test
    void listMyMistakes_retiredOnlyWithIncludeRetired_andAnotherMembersNever() throws Exception {
        var mine = id(create(ada, "PLAN", "Skipped my plan " + suffix));
        update(mine, member(ada), "PLAN", "Skipped my plan " + suffix, true).andExpect(status().isOk());
        create(bob, "PLAN", "Bob's own " + suffix);

        assertThat(list(ada, false).findValuesAsText("name")).doesNotContain("Skipped my plan " + suffix);
        assertThat(list(ada, true).findValuesAsText("name"))
                .contains("Skipped my plan " + suffix)
                .doesNotContain("Bob's own " + suffix);
        send(get(BASE).param("includeRetired", "maybe"), member(ada), null).andExpect(status().isBadRequest());
    }

    // --- POST /api/v1/journal/mistakes

    @Test
    void createMistake_valid_isActiveCustom() throws Exception {
        var created = create(ada, "RISK", "  Too much leverage  ");

        assertThat(created.get("name").asText()).isEqualTo("Too much leverage");
        assertThat(created.get("group").asText()).isEqualTo("RISK");
        assertThat(created.get("isDefault").asBoolean()).isFalse();
        assertThat(created.get("retired").asBoolean()).isFalse();
        assertThat(jdbc.queryForObject(
                        "SELECT seed_key IS NULL FROM journal.mistakes WHERE id = ?", Boolean.class, id(created)))
                .isTrue();
    }

    @Test
    void createMistake_invalid_isValidationFailed() throws Exception {
        code(send(post(BASE), member(ada), body("RISK", "x")), 400, "VALIDATION_FAILED");
        code(send(post(BASE), member(ada), body("MINDSET", "Valid name")), 400, "VALIDATION_FAILED");
        code(send(post(BASE), member(ada), mapper.createObjectNode().put("group", "RISK")), 400, "VALIDATION_FAILED");
        send(post(BASE), unverified(ada), body("RISK", "Valid name")).andExpect(status().isForbidden());
    }

    @Test
    void createMistake_nameTakenIgnoringCase_isConflict_anotherMemberMayUseIt() throws Exception {
        list(ada, false);

        code(send(post(BASE), member(ada), body("RISK", "FOMO ENTRY")), 409, "MISTAKE_NAME_TAKEN");
        create(bob, "RISK", "FOMO ENTRY");
    }

    // --- PUT /api/v1/journal/mistakes/{id}

    @Test
    void updateMistake_renamesRegroupsAndRetiresADefault() throws Exception {
        list(ada, false);
        var oversized = byName(ada, "Oversized");

        var updated = read(update(oversized, member(ada), "PSYCHOLOGY", "Too big", true)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store")));

        assertThat(updated.get("name").asText()).isEqualTo("Too big");
        assertThat(updated.get("group").asText()).isEqualTo("PSYCHOLOGY");
        assertThat(updated.get("retired").asBoolean()).isTrue();
        assertThat(updated.get("isDefault").asBoolean()).isTrue();
        assertThat(read(update(oversized, member(ada), "PSYCHOLOGY", "Too big", false))
                        .get("retired")
                        .asBoolean())
                .isFalse();
    }

    @Test
    void updateMistake_validationNotFoundAndConflicts() throws Exception {
        var first = id(create(ada, "PLAN", "First " + suffix));
        id(create(ada, "PLAN", "Second " + suffix));

        code(update(first, member(ada), "PLAN", " ", false), 400, "VALIDATION_FAILED");
        code(update(first, member(bob), "PLAN", "Mine now", false), 404, "MISTAKE_NOT_FOUND");
        code(update(first, administrator(bob), "PLAN", "Mine now", false), 404, "MISTAKE_NOT_FOUND");
        code(update(UUID.randomUUID(), member(ada), "PLAN", "Nothing", false), 404, "MISTAKE_NOT_FOUND");
        code(update(first, member(ada), "PLAN", "second " + suffix, false), 409, "MISTAKE_NAME_TAKEN");
        update(first, unverified(ada), "PLAN", "Whatever", false).andExpect(status().isForbidden());
    }

    // --- POST /api/v1/journal/mistakes/{id}/merge

    @Test
    void mergeMistake_movesRowsAddsCosts_retiresTheSource_whichCannotComeBack() throws Exception {
        var source = id(create(ada, "EXECUTION", "Exited early " + suffix));
        var target = id(create(ada, "EXECUTION", "Cut winners " + suffix));
        var both = trade(ada);
        var bothNull = trade(ada);
        var onlySource = trade(ada);
        var capped = trade(ada);
        replace(both, member(ada), source, "0.5", target, "1.2500").andExpect(status().isOk());
        replace(bothNull, member(ada), source, null, target, null).andExpect(status().isOk());
        replace(onlySource, member(ada), source, "2").andExpect(status().isOk());
        replace(capped, member(ada), source, "60", target, "70").andExpect(status().isOk());

        merge(source, member(ada), target)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.movedTrades").value(4));

        assertThat(cost(both, target)).isEqualByComparingTo("1.75");
        assertThat(cost(bothNull, target)).isNull();
        assertThat(cost(onlySource, target)).isEqualByComparingTo("2");
        assertThat(cost(capped, target)).isEqualByComparingTo("100");
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.trade_mistakes WHERE mistake_id = ?", Integer.class, source))
                .isZero();
        var merged = jdbc.queryForMap("SELECT retired, merged_into_id FROM journal.mistakes WHERE id = ?", source);
        assertThat(merged.get("retired")).isEqualTo(true);
        assertThat(merged.get("merged_into_id")).isEqualTo(target);
        for (var item : list(ada, true)) {
            if (id(item).equals(target)) {
                assertThat(item.get("tradeCount").asLong()).isEqualTo(4);
            }
            if (id(item).equals(source)) {
                assertThat(item.get("mergedIntoId").asText()).isEqualTo(target.toString());
            }
        }
        code(update(source, member(ada), "EXECUTION", "Exited early " + suffix, false), 409, "MISTAKE_MERGED");
        update(source, member(ada), "EXECUTION", "Exited early (old) " + suffix, true)
                .andExpect(status().isOk());
    }

    @Test
    void mergeMistake_invalidPairsNotFoundAndValidation() throws Exception {
        var source = id(create(ada, "PLAN", "Source " + suffix));
        var retired = id(create(ada, "PLAN", "Retired " + suffix));
        update(retired, member(ada), "PLAN", "Retired " + suffix, true).andExpect(status().isOk());
        var bobs = id(create(bob, "PLAN", "Bob's " + suffix));

        code(merge(source, member(ada), source), 409, "MISTAKE_MERGE_INVALID");
        code(merge(source, member(ada), retired), 409, "MISTAKE_MERGE_INVALID");
        code(merge(retired, member(ada), source), 409, "MISTAKE_MERGE_INVALID");
        code(merge(source, member(ada), bobs), 404, "MISTAKE_NOT_FOUND");
        code(merge(bobs, member(ada), source), 404, "MISTAKE_NOT_FOUND");
        code(merge(bobs, administrator(ada), source), 404, "MISTAKE_NOT_FOUND");
        code(
                send(post(BASE + "/" + source + "/merge"), member(ada), mapper.createObjectNode()),
                400,
                "VALIDATION_FAILED");
        merge(source, unverified(ada), retired).andExpect(status().isForbidden());
    }

    // --- GET and PUT /api/v1/journal/trades/{id}/mistakes

    @Test
    void replaceTradeMistakes_setsReplacesAndLists_byGroupThenName() throws Exception {
        list(ada, false);
        var trade = trade(ada);
        var fomo = byName(ada, "FOMO entry");
        var late = byName(ada, "Late entry (chased)");
        var oversized = byName(ada, "Oversized");

        var set = read(replace(trade, member(ada), fomo, "1.2345", late, null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store")));
        assertThat(set.findValuesAsText("name")).containsExactly("Late entry (chased)", "FOMO entry");
        assertThat(set.get(1).get("costR").asText()).isEqualTo("1.2345");
        assertThat(set.get(0).get("costR").isNull()).isTrue();
        assertThat(set.get(0).get("group").asText()).isEqualTo("EXECUTION");

        var created = jdbc.queryForObject(
                "SELECT created_at FROM journal.trade_mistakes WHERE trade_id = ? AND mistake_id = ?",
                Instant.class,
                trade,
                fomo);
        replace(trade, member(ada), fomo, "2", oversized, "0").andExpect(status().isOk());

        var listed = read(send(get("/api/v1/journal/trades/" + trade + "/mistakes"), member(ada), null)
                .andExpect(status().isOk()));
        assertThat(listed.findValuesAsText("name")).containsExactly("Oversized", "FOMO entry");
        assertThat(listed.get(0).get("costR").asText()).isEqualTo("0");
        assertThat(cost(trade, fomo)).isEqualByComparingTo("2");
        assertThat(jdbc.queryForObject(
                        "SELECT created_at FROM journal.trade_mistakes WHERE trade_id = ? AND mistake_id = ?",
                        Instant.class,
                        trade,
                        fomo))
                .isEqualTo(created);

        replace(trade, member(ada))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void replaceTradeMistakes_invalidItems_areValidationErrors() throws Exception {
        var trade = trade(ada);
        var id = id(create(ada, "PLAN", "No plan " + suffix));
        var tooMany = new Object[42];
        for (var i = 0; i < 42; i += 2) {
            tooMany[i] = UUID.randomUUID();
            tooMany[i + 1] = null;
        }

        code(replace(trade, member(ada), id, "1.23456"), 400, "VALIDATION_FAILED");
        code(replace(trade, member(ada), id, "100.5"), 400, "VALIDATION_FAILED");
        code(replace(trade, member(ada), id, "-1"), 400, "VALIDATION_FAILED");
        code(replace(trade, member(ada), id, "1", id, "2"), 400, "VALIDATION_FAILED");
        code(replace(trade, member(ada), tooMany), 400, "VALIDATION_FAILED");
        code(
                send(put("/api/v1/journal/trades/" + trade + "/mistakes"), member(ada), mapper.createObjectNode()),
                400,
                "VALIDATION_FAILED");
    }

    @Test
    void replaceTradeMistakes_anotherMembersTradeOrMistake_isNotFound_alsoForAnAdministrator() throws Exception {
        var trade = trade(ada);
        var mine = id(create(ada, "PLAN", "Mine " + suffix));
        var bobs = id(create(bob, "PLAN", "Bob's " + suffix));

        code(replace(trade, member(bob), bobs, null), 404, "TRADE_NOT_FOUND");
        code(replace(trade, administrator(bob)), 404, "TRADE_NOT_FOUND");
        code(send(get("/api/v1/journal/trades/" + trade + "/mistakes"), member(bob), null), 404, "TRADE_NOT_FOUND");
        code(
                send(get("/api/v1/journal/trades/" + trade + "/mistakes"), administrator(bob), null),
                404,
                "TRADE_NOT_FOUND");
        code(replace(UUID.randomUUID(), member(ada), mine, null), 404, "TRADE_NOT_FOUND");
        code(replace(trade, member(ada), mine, null, bobs, null), 404, "MISTAKE_NOT_FOUND");
        code(replace(trade, member(ada), UUID.randomUUID(), null), 404, "MISTAKE_NOT_FOUND");
        replace(trade, unverified(ada), mine, null).andExpect(status().isForbidden());
        send(get("/api/v1/journal/trades/" + trade + "/mistakes"), unverified(ada), null)
                .andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.trade_mistakes WHERE trade_id = ?", Integer.class, trade))
                .isZero();
    }

    @Test
    void replaceTradeMistakes_retiredMistake_staysOnItsTrade_butIsRefusedOnAnother() throws Exception {
        var first = trade(ada);
        var second = trade(ada);
        var old = id(create(ada, "PLAN", "Old habit " + suffix));
        replace(first, member(ada), old, "1").andExpect(status().isOk());
        update(old, member(ada), "PLAN", "Old habit " + suffix, true).andExpect(status().isOk());

        var kept = read(replace(first, member(ada), old, "1.5").andExpect(status().isOk()));

        assertThat(kept.get(0).get("retired").asBoolean()).isTrue();
        assertThat(kept.get(0).get("costR").asText()).isEqualTo("1.5");
        code(replace(second, member(ada), old, null), 409, "MISTAKE_RETIRED");
    }

    @Test
    void replaceTradeMistakes_concurrentReplacementsOfOneTrade_leaveOneOfTheSets() throws Exception {
        var trade = trade(ada);
        var a = id(create(ada, "PLAN", "Set A " + suffix));
        var b = id(create(ada, "RISK", "Set B " + suffix));
        var calls = new ArrayList<Callable<Integer>>();
        for (var i = 0; i < 6; i++) {
            var cost = String.valueOf(i);
            calls.add(() -> (Integer.parseInt(cost) % 2 == 0
                            ? replace(trade, member(ada), a, cost, b, null)
                            : replace(trade, member(ada), b, cost))
                    .andReturn()
                    .getResponse()
                    .getStatus());
        }

        assertThat(concurrently(calls)).containsOnly(200);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.trade_mistakes WHERE trade_id = ?", Integer.class, trade))
                .isBetween(1, 2);
    }

    @Test
    void deleteTrade_deletesItsMistakeRows_theMistakesStay() throws Exception {
        var trade = trade(ada);
        var id = id(create(ada, "PLAN", "Kept " + suffix));
        replace(trade, member(ada), id, "1").andExpect(status().isOk());

        send(delete("/api/v1/journal/trades/" + trade), member(ada), null).andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.trade_mistakes WHERE trade_id = ?", Integer.class, trade))
                .isZero();
        assertThat(rows("mistakes", ada)).isEqualTo(1);
    }

    // --- export and account deletion (decision 32)

    @SuppressWarnings("unchecked")
    @Test
    void export_holdsTheOwnersMistakesWithTheirTrades_deletionRemovesThemOnce() throws Exception {
        var trade = trade(ada);
        var id = id(create(ada, "RISK", "Exported " + suffix));
        replace(trade, member(ada), id, "0.25").andExpect(status().isOk());
        create(bob, "RISK", "Bob keeps " + suffix);

        var data = (Map<String, Object>) exporter.export(ada).data();

        assertThat((List<ExportedMistake>) data.get("mistakes")).singleElement().satisfies(m -> {
            assertThat(m.name()).isEqualTo("Exported " + suffix);
            assertThat(m.trades()).containsExactly(new ExportedMistake.OnTrade(trade, "0.25"));
        });
        assertThat(mapper.writeValueAsString(data)).doesNotContain("Bob keeps");

        var event = new EventEnvelope(
                UUID.randomUUID(),
                "identity.user.deleted",
                1,
                Instant.now(),
                "identity",
                mapper.createObjectNode().put("userId", ada.toString()));
        events.deliverTo(JournalAccountDeletion.NAME, event);
        events.deliverTo(JournalAccountDeletion.NAME, event);

        assertThat(rows("trade_mistakes", ada)).isZero();
        assertThat(rows("mistakes", ada)).isZero();
        assertThat(rows("trades", ada)).isZero();
        assertThat(rows("mistakes", bob)).isEqualTo(1);
    }
}
