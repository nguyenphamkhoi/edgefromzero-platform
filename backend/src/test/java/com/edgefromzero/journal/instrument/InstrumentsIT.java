package com.edgefromzero.journal.instrument;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.journal.JournalIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;

/**
 * JRN-01 Instruments against PostgreSQL: the default list copied on the first read (also by two first reads at once), the
 * four endpoints with their cases, the symbol constraint, the owner check and the refusal of a delete by a foreign key
 * named {@code trades_instrument_fk}.
 */
class InstrumentsIT extends JournalIntegrationTest {

    private static final String BASE = "/api/v1/journal/instruments";

    private ObjectNode body(String symbol) {
        return mapper.createObjectNode()
                .put("symbol", symbol)
                .put("contractSize", "25")
                .put("tickSize", "0.5")
                .put("tickValue", "12.5")
                .put("digits", 1)
                .put("quoteCurrency", "EUR");
    }

    private JsonNode create(UUID owner, String symbol) throws Exception {
        return read(send(post(BASE), member(owner), body(symbol)).andExpect(status().isCreated()));
    }

    private JsonNode list(UUID owner) throws Exception {
        return read(send(get(BASE).param("size", "100"), member(owner), null).andExpect(status().isOk()));
    }

    private List<String> symbols(JsonNode page) {
        var symbols = new ArrayList<String>();
        page.get("items").forEach(item -> symbols.add(item.get("symbol").asText()));
        return symbols;
    }

    private JsonNode item(JsonNode page, String symbol) {
        for (var item : page.get("items")) {
            if (item.get("symbol").asText().equals(symbol)) {
                return item;
            }
        }
        throw new AssertionError("No instrument " + symbol);
    }

    private int rowsOf(UUID owner) {
        return jdbc.queryForObject("SELECT count(*) FROM journal.instruments WHERE user_id = ?", Integer.class, owner);
    }

    // --- the schema

    @Test
    void constraints_refuseRowsTheCodeWouldRefuse() {
        var now = Timestamp.from(Instant.now());
        var insert = "INSERT INTO journal.instruments (id, created_at, updated_at, created_by, updated_by, version,"
                + " user_id, symbol, contract_size, tick_size, tick_value, digits, quote_currency)"
                + " VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, ?, ?, ?, ?, ?)";

        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), now, now, ada, "EUR/USD", 1, 1, 1, 2, "USD"))
                .hasMessageContaining("instruments_symbol_chk");
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), now, now, ada, "A", 0, 1, 1, 2, "USD"))
                .hasMessageContaining("instruments_contract_size_chk");
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), now, now, ada, "A", 1, 1, 1, 9, "USD"))
                .hasMessageContaining("instruments_digits_chk");
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), now, now, ada, "A", 1, 1, 1, 2, "usd"))
                .hasMessageContaining("instruments_quote_currency_chk");
    }

    // --- GET /api/v1/journal/instruments

    @Test
    void listMyInstruments_firstRead_copiesTheSevenDefaultsWithTheirValuesBySymbol() throws Exception {
        var page = list(ada);

        assertThat(symbols(page)).containsExactly("BTCUSD", "EURUSD", "GBPUSD", "NAS100", "US30", "USDJPY", "XAUUSD");
        assertThat(page.get("total").asLong()).isEqualTo(7);
        var gold = item(page, "XAUUSD");
        assertThat(gold.get("contractSize").asText()).isEqualTo("100");
        assertThat(gold.get("tickSize").asText()).isEqualTo("0.01");
        assertThat(gold.get("tickValue").asText()).isEqualTo("1");
        assertThat(gold.get("digits").asInt()).isEqualTo(2);
        assertThat(gold.get("quoteCurrency").asText()).isEqualTo("USD");
        var euro = item(page, "EURUSD");
        assertThat(euro.get("contractSize").asText()).isEqualTo("100000");
        assertThat(euro.get("tickSize").asText()).isEqualTo("0.00001");
        assertThat(euro.get("digits").asInt()).isEqualTo(5);
        var yen = item(page, "USDJPY");
        assertThat(yen.get("tickSize").asText()).isEqualTo("0.001");
        assertThat(yen.get("tickValue").asText()).isEqualTo("0.67");
        assertThat(yen.get("quoteCurrency").asText()).isEqualTo("JPY");
        var dow = item(page, "US30");
        assertThat(dow.get("contractSize").asText()).isEqualTo("1");
        assertThat(dow.get("tickValue").asText()).isEqualTo("0.01");
        assertThat(list(ada).get("total").asLong()).isEqualTo(7);
        assertThat(rowsOf(bob)).isZero();
    }

    @Test
    void listMyInstruments_twoFirstReadsAtOnce_makeSevenRows() throws Exception {
        var calls = new ArrayList<Callable<Integer>>();
        for (int i = 0; i < 4; i++) {
            calls.add(() ->
                    send(get(BASE), member(ada), null).andReturn().getResponse().getStatus());
        }

        assertThat(concurrently(calls)).containsOnly(200);
        assertThat(rowsOf(ada)).isEqualTo(7);
    }

    @Test
    void listMyInstruments_afterADefaultWasDeleted_doesNotCopyItAgain() throws Exception {
        var gold = item(list(ada), "XAUUSD");
        send(delete(BASE + "/" + id(gold)), member(ada), null).andExpect(status().isNoContent());

        assertThat(symbols(list(ada))).doesNotContain("XAUUSD").hasSize(6);
    }

    @Test
    void listMyInstruments_badPagingOrNoJournalUse_isRefused() throws Exception {
        send(get(BASE).param("size", "101"), member(ada), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(get(BASE), unverified(ada), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        assertThat(rowsOf(ada)).isZero();
    }

    // --- POST /api/v1/journal/instruments

    @Test
    void createInstrument_member_isStoredAsTheMembersOwn() throws Exception {
        var created = create(ada, "GER40.cash");

        assertThat(created.get("symbol").asText()).isEqualTo("GER40.cash");
        assertThat(created.get("contractSize").asText()).isEqualTo("25");
        assertThat(created.get("tickValue").asText()).isEqualTo("12.5");
        assertThat(created.get("version").asLong()).isZero();
        var row = jdbc.queryForMap("SELECT user_id, seed_key FROM journal.instruments WHERE id = ?", id(created));
        assertThat(row.get("user_id")).isEqualTo(ada);
        assertThat(row.get("seed_key")).isNull();
    }

    @Test
    void createInstrument_brokenRules_areValidationFailed() throws Exception {
        var bodies = List.of(
                body(""),
                body("EUR/USD"),
                body("x".repeat(21)),
                body("A").put("contractSize", "0"),
                body("A").put("tickSize", "0.000000001"),
                body("A").put("tickValue", "0.00001"),
                body("A").put("tickValue", "-1"),
                body("A").put("digits", 9),
                body("A").put("quoteCurrency", "eur"),
                body("A").putNull("contractSize"));
        for (var request : bodies) {
            send(post(BASE), member(ada), request)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
        assertThat(rowsOf(ada)).isZero();
    }

    @Test
    void createInstrument_symbolTakenInAnyCase_isInstrumentSymbolTaken() throws Exception {
        list(ada);

        send(post(BASE), member(ada), body("xauusd"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSTRUMENT_SYMBOL_TAKEN"));
        create(bob, "xauusd");
    }

    @Test
    void createInstrument_sameSymbolConcurrently_oneWinsTheOthersAreSymbolTaken() throws Exception {
        var calls = new ArrayList<Callable<Integer>>();
        for (int i = 0; i < 4; i++) {
            var spelling = i % 2 == 0 ? "UK100" : "uk100";
            calls.add(() -> send(post(BASE), member(ada), body(spelling))
                    .andReturn()
                    .getResponse()
                    .getStatus());
        }

        var statuses = concurrently(calls);

        assertThat(statuses).containsOnly(201, 409);
        assertThat(statuses).filteredOn(code -> code == 201).hasSize(1);
        assertThat(rowsOf(ada)).isEqualTo(1);
    }

    // --- PUT /api/v1/journal/instruments/{id}

    @Test
    void updateInstrument_currentVersion_replacesTheSpecification_staleIsConflict() throws Exception {
        var gold = item(list(ada), "XAUUSD");
        var change = body("XAUUSD")
                .put("contractSize", "100")
                .put("tickSize", "0.01")
                .put("tickValue", "0.92")
                .put("digits", 2)
                .put("quoteCurrency", "USD")
                .put("version", 0);

        var updated = read(send(put(BASE + "/" + id(gold)), member(ada), change).andExpect(status().isOk()));

        assertThat(updated.get("tickValue").asText()).isEqualTo("0.92");
        assertThat(updated.get("version").asLong()).isEqualTo(1);
        send(put(BASE + "/" + id(gold)), member(ada), change)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    void updateInstrument_takenSymbolBrokenFieldOrUnknownId_isRefused() throws Exception {
        var ger = create(ada, "GER40");
        create(ada, "UK100");

        send(put(BASE + "/" + id(ger)), member(ada), body("uk100").put("version", 0))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSTRUMENT_SYMBOL_TAKEN"));
        send(
                        put(BASE + "/" + id(ger)),
                        member(ada),
                        body("GER40").put("digits", -1).put("version", 0))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(put(BASE + "/" + UUID.randomUUID()), member(ada), body("GER40").put("version", 0))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INSTRUMENT_NOT_FOUND"));
    }

    // --- the owner check

    @Test
    void anotherMembersInstrument_isNotFoundOnEveryEndpoint_alsoForAnAdministrator() throws Exception {
        var adas = create(ada, "ADA" + suffix.substring(0, 4));

        for (var token : List.of(member(bob), administrator(UUID.randomUUID()))) {
            send(put(BASE + "/" + id(adas)), token, body("TAKEN").put("version", 0))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("INSTRUMENT_NOT_FOUND"));
            send(delete(BASE + "/" + id(adas)), token, null)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("INSTRUMENT_NOT_FOUND"));
            var listed = read(send(get(BASE).param("size", "100"), token, null).andExpect(status().isOk()));
            assertThat(symbols(listed)).doesNotContain(adas.get("symbol").asText());
        }
        assertThat(jdbc.queryForObject("SELECT symbol FROM journal.instruments WHERE id = ?", String.class, id(adas)))
                .isEqualTo(adas.get("symbol").asText());
    }

    // --- DELETE /api/v1/journal/instruments/{id}

    @Test
    void deleteInstrument_referencedThroughTradesInstrumentFk_isInstrumentInUse() throws Exception {
        var used = create(ada, "USED");
        // Stands in for JRN-02's trades table: a row referencing the Instrument through a foreign key of that name.
        var table = "journal.it_instrument_refs_" + suffix;
        jdbc.execute("CREATE TABLE " + table + " (instrument_id UUID NOT NULL, user_id UUID NOT NULL,"
                + " CONSTRAINT trades_instrument_fk FOREIGN KEY (instrument_id, user_id)"
                + " REFERENCES journal.instruments (id, user_id))");
        try {
            jdbc.update("INSERT INTO " + table + " VALUES (?, ?)", id(used), ada);

            send(delete(BASE + "/" + id(used)), member(ada), null)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("INSTRUMENT_IN_USE"));
        } finally {
            jdbc.execute("DROP TABLE " + table);
        }
        send(delete(BASE + "/" + id(used)), member(ada), null).andExpect(status().isNoContent());
        send(delete(BASE + "/" + id(used)), member(ada), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INSTRUMENT_NOT_FOUND"));
    }
}
