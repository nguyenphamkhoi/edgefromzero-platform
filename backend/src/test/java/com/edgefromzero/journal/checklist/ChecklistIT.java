package com.edgefromzero.journal.checklist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.journal.JournalIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/**
 * JRN-12 against PostgreSQL: the Setup's Rules then the "avoid" items over the latest 30 Closed trades of every
 * account, retired Mistakes left out, merged ones counted under the target; a malformed id, forbidden, another member's
 * Setup (404, also for an Administrator), unknown Setup; the answers stored with the Plan keep their texts.
 */
class ChecklistIT extends JournalIntegrationTest {

    private static final String BASE = "/api/v1/journal/checklist";
    private static final Instant START = Instant.parse("2026-10-01T08:00:00Z");

    // --- helpers

    private UUID account(UUID owner, String name) throws Exception {
        var body = mapper.createObjectNode()
                .put("name", name + " " + suffix)
                .put("platform", "MT5")
                .put("kind", "DEMO")
                .put("currency", "USD")
                .put("serverUtcOffsetMinutes", 0)
                .put("startingBalance", "1000");
        return id(
                read(send(post("/api/v1/journal/accounts"), member(owner), body).andExpect(status().isCreated())));
    }

    private UUID instrument(UUID owner) throws Exception {
        var page = read(send(get("/api/v1/journal/instruments").param("size", "100"), member(owner), null)
                .andExpect(status().isOk()));
        for (var item : page.get("items")) {
            if (item.get("symbol").asText().equals("XAUUSD")) {
                return id(item);
            }
        }
        throw new AssertionError("No instrument XAUUSD");
    }

    /** A Trade on {@code account}, opened {@code hour} hours after the start and, when closed, closed 30 minutes later. */
    private UUID trade(UUID owner, UUID account, UUID instrument, int hour, boolean closed) throws Exception {
        var openedAt = START.plus(hour, ChronoUnit.HOURS);
        var body = mapper.createObjectNode()
                .put("accountId", account.toString())
                .put("instrumentId", instrument.toString())
                .put("direction", "LONG")
                .put("status", closed ? "CLOSED" : "OPEN")
                .put("commission", "0")
                .put("swap", "0")
                .put("openedAt", openedAt.toString())
                .put("entryPrice", "2000.00")
                .put("size", "1")
                .put("initialSl", "1990.00");
        var exits = body.putArray("exits");
        body.putArray("tags");
        if (closed) {
            exits.addObject()
                    .put("exitedAt", openedAt.plus(30, ChronoUnit.MINUTES).toString())
                    .put("price", "2010.00")
                    .put("size", "1");
        }
        return id(read(send(post("/api/v1/journal/trades"), member(owner), body).andExpect(status().isCreated())));
    }

    private UUID mistake(UUID owner, String name) throws Exception {
        var body = mapper.createObjectNode().put("group", "EXECUTION").put("name", name + " " + suffix);
        return id(
                read(send(post("/api/v1/journal/mistakes"), member(owner), body).andExpect(status().isCreated())));
    }

    private void mark(UUID owner, UUID trade, UUID... mistakes) throws Exception {
        var body = mapper.createObjectNode();
        var items = body.putArray("items");
        for (var mistake : mistakes) {
            items.addObject().put("mistakeId", mistake.toString());
        }
        send(put("/api/v1/journal/trades/" + trade + "/mistakes"), member(owner), body)
                .andExpect(status().isOk());
    }

    private ObjectNode setupBody(String name, List<String> rules) {
        var body = mapper.createObjectNode().put("name", name + " " + suffix);
        body.putArray("timeframes").add("H1");
        var array = body.putArray("rules");
        rules.forEach(array::add);
        body.putArray("confluences");
        return body;
    }

    private JsonNode setup(UUID owner, String name, List<String> rules) throws Exception {
        return read(send(post("/api/v1/journal/setups"), member(owner), setupBody(name, rules))
                .andExpect(status().isCreated()));
    }

    private void editSetup(UUID owner, JsonNode setup, List<String> rules, boolean active) throws Exception {
        var body = setupBody(setup.get("name").asText().replace(" " + suffix, ""), rules)
                .put("active", active)
                .put("version", setup.get("version").asLong());
        send(put("/api/v1/journal/setups/" + id(setup)), member(owner), body).andExpect(status().isOk());
    }

    private ResultActions checklist(String token, UUID setupId) throws Exception {
        var request = get(BASE);
        if (setupId != null) {
            request.param("setupId", setupId.toString());
        }
        return send(request, token, null);
    }

    private JsonNode items(UUID owner, UUID setupId) throws Exception {
        return read(checklist(member(owner), setupId).andExpect(status().isOk()))
                .get("items");
    }

    private static List<String> texts(JsonNode items) {
        var texts = new ArrayList<String>();
        items.forEach(item -> texts.add(item.get("text").asText()));
        return texts;
    }

    // --- GET /api/v1/journal/checklist

    @Test
    void getMyChecklist_rulesThenTheTopThreeMistakes_mergedUnderTarget_retiredLeftOut() throws Exception {
        var setup = setup(ada, "Breakout", List.of("Trend on H4", "Volume rises"));
        var account = account(ada, "Main");
        var instrument = instrument(ada);
        var chased = mistake(ada, "Chased");
        var early = mistake(ada, "Early exit");
        var late = mistake(ada, "Late entry");
        var revenge = mistake(ada, "Revenge");
        var retired = mistake(ada, "Retired one");
        var trades = new ArrayList<UUID>();
        for (var hour = 0; hour < 6; hour++) {
            trades.add(trade(ada, account, instrument, hour, true));
        }
        mark(ada, trades.get(0), chased, retired);
        mark(ada, trades.get(1), early, retired);
        mark(ada, trades.get(2), early, retired);
        mark(ada, trades.get(3), late, revenge);
        mark(ada, trades.get(4), late, revenge, retired);
        mark(ada, trades.get(5), chased);
        var retiredBody = mapper.createObjectNode().put("group", "EXECUTION").put("name", "Retired one " + suffix);
        send(put("/api/v1/journal/mistakes/" + retired), member(ada), retiredBody.put("retired", true))
                .andExpect(status().isOk());
        send(
                        post("/api/v1/journal/mistakes/" + early + "/merge"),
                        member(ada),
                        mapper.createObjectNode().put("targetId", chased.toString()))
                .andExpect(status().isOk());

        var response = checklist(member(ada), id(setup))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"));
        var items = read(response).get("items");

        assertThat(texts(items))
                .containsExactly(
                        "Trend on H4",
                        "Volume rises",
                        "Avoid: Chased " + suffix,
                        "Avoid: Late entry " + suffix,
                        "Avoid: Revenge " + suffix);
        assertThat(items.get(0).get("itemKey").asText()).isEqualTo("rule:" + id(setup) + ":1");
        assertThat(items.get(1).get("source").asText()).isEqualTo("SETUP_RULE");
        assertThat(items.get(2).get("itemKey").asText()).isEqualTo("avoid:" + chased);
        assertThat(items.get(2).get("source").asText()).isEqualTo("AVOID_MISTAKE");
    }

    @Test
    void getMyChecklist_countsOnlyTheLatest30ClosedTrades_overEveryAccount() throws Exception {
        var main = account(ada, "Main");
        var second = account(ada, "Second");
        var instrument = instrument(ada);
        var oldest = mistake(ada, "Oldest");
        var recent = mistake(ada, "Recent");
        var onOpen = mistake(ada, "On open");
        var first = trade(ada, main, instrument, 0, true);
        mark(ada, first, oldest);
        UUID latest = null;
        for (var hour = 1; hour <= 30; hour++) {
            latest = trade(ada, hour % 2 == 0 ? main : second, instrument, hour, true);
        }
        mark(ada, latest, recent);
        var open = trade(ada, second, instrument, 40, false);
        mark(ada, open, onOpen, oldest);

        assertThat(texts(items(ada, null))).containsExactly("Avoid: Recent " + suffix);
    }

    @Test
    void getMyChecklist_withoutClosedTrades_givesOnlyTheRules_andRetiredSetupStillGivesThem() throws Exception {
        var setup = setup(ada, "Pullback", List.of("Pullback to the 50 EMA"));
        editSetup(ada, setup, List.of("Pullback to the 50 EMA"), false);

        assertThat(texts(items(ada, id(setup)))).containsExactly("Pullback to the 50 EMA");
        assertThat(items(ada, null)).isEmpty();
    }

    @Test
    void getMyChecklist_brokenSetupId_isMalformedRequest() throws Exception {
        send(get(BASE).param("setupId", "not-a-uuid"), member(ada), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void getMyChecklist_withoutJournalUse_isForbidden_withoutToken_unauthorized() throws Exception {
        checklist(unverified(ada), null).andExpect(status().isForbidden());
        checklist(null, null).andExpect(status().isUnauthorized());
    }

    @Test
    void getMyChecklist_anotherMembersSetup_isNotFound_alsoForAnAdministrator() throws Exception {
        var bobs = setup(bob, "Bob's breakout", List.of("Bob's rule"));

        checklist(member(ada), id(bobs))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SETUP_NOT_FOUND"));
        checklist(administrator(ada), id(bobs))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SETUP_NOT_FOUND"));
    }

    @Test
    void getMyChecklist_unknownSetup_isNotFound() throws Exception {
        checklist(member(ada), UUID.randomUUID())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SETUP_NOT_FOUND"));
    }

    // --- the answers stored with the Plan (hand-over from JRN-05)

    @Test
    void savedAnswers_keepTheItemsTextsAfterTheSetupChanges() throws Exception {
        var setup = setup(ada, "Range", List.of("Range on H1"));
        var trade = trade(ada, account(ada, "Main"), instrument(ada), 0, false);
        var item = items(ada, id(setup)).get(0);
        var plan = mapper.createObjectNode().put("setupId", id(setup).toString());
        plan.putArray("confluences");
        plan.putArray("emotionsBefore");
        plan.putArray("checklist")
                .addObject()
                .put("itemKey", item.get("itemKey").asText())
                .put("itemText", item.get("text").asText())
                .put("answer", "NO");
        send(put("/api/v1/journal/trades/" + trade + "/plan"), member(ada), plan)
                .andExpect(status().isOk());
        editSetup(ada, setup, List.of("Range on H4"), true);

        var stored = read(send(get("/api/v1/journal/trades/" + trade + "/plan"), member(ada), null)
                        .andExpect(status().isOk()))
                .get("checklist");

        assertThat(texts(items(ada, id(setup)))).containsExactly("Range on H4");
        assertThat(stored).hasSize(1);
        assertThat(stored.get(0).get("itemKey").asText()).isEqualTo("rule:" + id(setup) + ":1");
        assertThat(stored.get(0).get("itemText").asText()).isEqualTo("Range on H1");
        assertThat(stored.get(0).get("answer").asText()).isEqualTo("NO");
    }
}
