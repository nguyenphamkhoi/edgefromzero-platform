package com.edgefromzero.journal.account;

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
 * JRN-01 Trading accounts against PostgreSQL: the four endpoints with their cases, the name constraint under concurrency,
 * the owner check (another member's id and an Administrator's token answer 404), the first account seeding the default
 * Instruments, and the refusal of a delete by a foreign key named {@code trades_account_fk}.
 */
class TradingAccountsIT extends JournalIntegrationTest {

    private static final String BASE = "/api/v1/journal/accounts";

    private ObjectNode body(String name) {
        return mapper.createObjectNode()
                .put("name", name)
                .put("broker", "IC Markets")
                .put("platform", "MT5")
                .put("kind", "DEMO")
                .put("currency", "USD")
                .put("serverUtcOffsetMinutes", 120)
                .put("startingBalance", "10000.50");
    }

    private ObjectNode update(JsonNode account, String name, boolean archived) {
        return body(name)
                .put("archived", archived)
                .put("version", account.get("version").asLong());
    }

    private JsonNode create(UUID owner, String name) throws Exception {
        return read(send(post(BASE), member(owner), body(name)).andExpect(status().isCreated()));
    }

    private List<String> names(JsonNode page) {
        var names = new ArrayList<String>();
        page.get("items").forEach(item -> names.add(item.get("name").asText()));
        return names;
    }

    // --- the schema

    @Test
    void constraints_refuseRowsTheCodeWouldRefuse() {
        var now = Timestamp.from(Instant.now());
        var insert =
                "INSERT INTO journal.trading_accounts (id, created_at, updated_at, created_by, updated_by, version,"
                        + " user_id, name, platform, kind, currency, server_utc_offset_minutes, starting_balance)"
                        + " VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, ?, ?, ?, ?, ?)";

        assertThatThrownBy(
                        () -> jdbc.update(insert, UUID.randomUUID(), now, now, ada, " x", "MT5", "DEMO", "USD", 0, 0))
                .hasMessageContaining("trading_accounts_name_chk");
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), now, now, ada, "x", "MT4", "DEMO", "USD", 0, 0))
                .hasMessageContaining("trading_accounts_platform_chk");
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), now, now, ada, "x", "MT5", "REAL", "USD", 0, 0))
                .hasMessageContaining("trading_accounts_kind_chk");
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), now, now, ada, "x", "MT5", "DEMO", "usd", 0, 0))
                .hasMessageContaining("trading_accounts_currency_chk");
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), now, now, ada, "x", "MT5", "DEMO", "USD", 7, 0))
                .hasMessageContaining("trading_accounts_offset_chk");
        assertThatThrownBy(
                        () -> jdbc.update(insert, UUID.randomUUID(), now, now, ada, "x", "MT5", "DEMO", "USD", 0, -1))
                .hasMessageContaining("trading_accounts_balance_chk");
    }

    // --- POST /api/v1/journal/accounts

    @Test
    void createTradingAccount_member_isStoredWithDecimalStringsAndSeedsTheInstruments() throws Exception {
        var created = create(ada, "  Main demo " + suffix + " ");

        assertThat(created.get("name").asText()).isEqualTo("Main demo " + suffix);
        assertThat(created.get("broker").asText()).isEqualTo("IC Markets");
        assertThat(created.get("platform").asText()).isEqualTo("MT5");
        assertThat(created.get("kind").asText()).isEqualTo("DEMO");
        assertThat(created.get("currency").asText()).isEqualTo("USD");
        assertThat(created.get("serverUtcOffsetMinutes").asInt()).isEqualTo(120);
        assertThat(created.get("startingBalance").isTextual()).isTrue();
        assertThat(created.get("startingBalance").asText()).isEqualTo("10000.5");
        assertThat(created.get("archived").asBoolean()).isFalse();
        assertThat(created.get("loginLinked").asBoolean()).isFalse();
        assertThat(created.get("version").asLong()).isZero();
        var row = jdbc.queryForMap(
                "SELECT user_id, created_by, starting_balance FROM journal.trading_accounts WHERE id = ?", id(created));
        assertThat(row.get("user_id")).isEqualTo(ada);
        assertThat(row.get("created_by")).isEqualTo(ada.toString());
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.instruments WHERE user_id = ? AND seed_key IS NOT NULL",
                        Integer.class,
                        ada))
                .isEqualTo(7);
    }

    @Test
    void createTradingAccount_brokenRules_areValidationFailed() throws Exception {
        var bodies = List.of(
                body(""),
                body("   "),
                body("x".repeat(51)),
                body("A").put("broker", "b".repeat(51)),
                body("A").put("platform", "MT4"),
                body("A").put("kind", "demo"),
                body("A").put("currency", "usd"),
                body("A").put("currency", "USDT"),
                body("A").put("serverUtcOffsetMinutes", 7),
                body("A").put("serverUtcOffsetMinutes", 855),
                body("A").put("startingBalance", "-1"),
                body("A").put("startingBalance", "1.00001"),
                body("A").put("startingBalance", "1e5"),
                body("A").putNull("name"),
                body("A").putNull("startingBalance"));
        for (var request : bodies) {
            send(post(BASE), member(ada), request)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.trading_accounts WHERE user_id = ?", Integer.class, ada))
                .isZero();
    }

    @Test
    void createTradingAccount_withoutJournalUseOrSignIn_isRefused() throws Exception {
        send(post(BASE), unverified(ada), body("Main " + suffix))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        send(post(BASE), null, body("Main " + suffix)).andExpect(status().isUnauthorized());
        send(get(BASE), unverified(ada), null).andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.trading_accounts WHERE user_id = ?", Integer.class, ada))
                .isZero();
    }

    @Test
    void createTradingAccount_nameTakenInAnyCase_isAccountNameTaken_anotherMemberMayUseIt() throws Exception {
        create(ada, "Main");

        send(post(BASE), member(ada), body("MAIN"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NAME_TAKEN"));
        create(bob, "Main");
    }

    @Test
    void createTradingAccount_sameNameConcurrently_oneWinsTheOthersAreNameTaken() throws Exception {
        var calls = new ArrayList<Callable<Integer>>();
        for (int i = 0; i < 6; i++) {
            var spelling = i % 2 == 0 ? "Race" : "race";
            calls.add(() -> send(post(BASE), member(ada), body(spelling))
                    .andReturn()
                    .getResponse()
                    .getStatus());
        }

        var statuses = concurrently(calls);

        assertThat(statuses).containsOnly(201, 409);
        assertThat(statuses).filteredOn(code -> code == 201).hasSize(1);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.trading_accounts WHERE user_id = ?", Integer.class, ada))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.instruments WHERE user_id = ?", Integer.class, ada))
                .isEqualTo(7);
    }

    // --- GET /api/v1/journal/accounts

    @Test
    void listMyTradingAccounts_byNameWithTheArchivedFilterAndPaging() throws Exception {
        var zulu = create(ada, "Zulu");
        create(ada, "alpha");
        create(ada, "Bravo");
        create(bob, "Bob's");
        send(put(BASE + "/" + id(zulu)), member(ada), update(zulu, "Zulu", true))
                .andExpect(status().isOk());

        var active = read(send(get(BASE), member(ada), null).andExpect(status().isOk()));
        var archived = read(send(get(BASE).param("archived", "true"), member(ada), null));
        var all =
                read(send(get(BASE).param("archived", "all").param("page", "1").param("size", "2"), member(ada), null));

        assertThat(names(active)).containsExactly("alpha", "Bravo");
        assertThat(active.get("total").asLong()).isEqualTo(2);
        assertThat(active.get("page").asInt()).isZero();
        assertThat(names(archived)).containsExactly("Zulu");
        assertThat(archived.get("items").get(0).get("archived").asBoolean()).isTrue();
        assertThat(names(all)).containsExactly("Zulu");
        assertThat(all.get("total").asLong()).isEqualTo(3);
        assertThat(all.get("size").asInt()).isEqualTo(2);
    }

    @Test
    void listMyTradingAccounts_badFilterOrPaging_isValidationFailed() throws Exception {
        for (var request : List.of(
                get(BASE).param("archived", "maybe"),
                get(BASE).param("size", "0"),
                get(BASE).param("size", "101"),
                get(BASE).param("page", "-1"))) {
            send(request, member(ada), null)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
    }

    @Test
    void listMyTradingAccounts_loginLinked_isTrueOnceAnImportStoredTheHash() throws Exception {
        var created = create(ada, "Linked");
        jdbc.update(
                "UPDATE journal.trading_accounts SET login_number_hash = ? WHERE id = ?", "a".repeat(64), id(created));

        var page = read(send(get(BASE), member(ada), null));

        assertThat(page.get("items").get(0).get("loginLinked").asBoolean()).isTrue();
        assertThat(page.get("items").get(0).has("loginNumberHash")).isFalse();
    }

    // --- PUT /api/v1/journal/accounts/{id}

    @Test
    void updateTradingAccount_currentVersion_replacesTheFieldsAndRaisesTheVersion() throws Exception {
        var created = create(ada, "Main");
        var change = update(created, "Live one", true)
                .put("kind", "LIVE")
                .put("currency", "EUR")
                .put("serverUtcOffsetMinutes", -345)
                .put("startingBalance", "0")
                .putNull("broker");

        var updated =
                read(send(put(BASE + "/" + id(created)), member(ada), change).andExpect(status().isOk()));

        assertThat(updated.get("name").asText()).isEqualTo("Live one");
        assertThat(updated.get("kind").asText()).isEqualTo("LIVE");
        assertThat(updated.get("broker").isNull()).isTrue();
        assertThat(updated.get("serverUtcOffsetMinutes").asInt()).isEqualTo(-345);
        assertThat(updated.get("startingBalance").asText()).isEqualTo("0");
        assertThat(updated.get("archived").asBoolean()).isTrue();
        assertThat(updated.get("version").asLong()).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT version FROM journal.trading_accounts WHERE id = ?", Long.class, id(created)))
                .isEqualTo(1);
    }

    @Test
    void updateTradingAccount_staleVersionTakenNameOrBrokenField_isRefused() throws Exception {
        var main = create(ada, "Main");
        create(ada, "Second");

        send(
                        put(BASE + "/" + id(main)),
                        member(ada),
                        update(main, "Main", false).put("version", 5))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        send(put(BASE + "/" + id(main)), member(ada), update(main, "second", false))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NAME_TAKEN"));
        send(
                        put(BASE + "/" + id(main)),
                        member(ada),
                        update(main, "Main", false).put("currency", "eur"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(
                        put(BASE + "/" + id(main)),
                        member(ada),
                        update(main, "Main", false).putNull("version"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(put(BASE + "/" + UUID.randomUUID()), member(ada), update(main, "Main", false))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TRADING_ACCOUNT_NOT_FOUND"));
    }

    // --- the owner check

    @Test
    void anotherMembersAccount_isNotFoundOnEveryEndpoint_alsoForAnAdministrator() throws Exception {
        var adas = create(ada, "Ada's " + suffix);
        var admin = UUID.randomUUID();

        for (var token : List.of(member(bob), administrator(admin))) {
            send(put(BASE + "/" + id(adas)), token, update(adas, "Taken over", true))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("TRADING_ACCOUNT_NOT_FOUND"));
            send(delete(BASE + "/" + id(adas)), token, null)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("TRADING_ACCOUNT_NOT_FOUND"));
            var listed =
                    read(send(get(BASE).param("archived", "all"), token, null).andExpect(status().isOk()));
            assertThat(names(listed)).doesNotContain("Ada's " + suffix);
        }
        var row = jdbc.queryForMap("SELECT name, archived FROM journal.trading_accounts WHERE id = ?", id(adas));
        assertThat(row.get("name")).isEqualTo("Ada's " + suffix);
        assertThat(row.get("archived")).isEqualTo(false);
    }

    // --- DELETE /api/v1/journal/accounts/{id}

    @Test
    void deleteTradingAccount_unused_isGoneThenNotFound() throws Exception {
        var created = create(ada, "Unused");

        send(delete(BASE + "/" + id(created)), member(ada), null).andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.trading_accounts WHERE id = ?", Integer.class, id(created)))
                .isZero();
        send(delete(BASE + "/" + id(created)), member(ada), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TRADING_ACCOUNT_NOT_FOUND"));
    }

    @Test
    void deleteTradingAccount_referencedThroughTradesAccountFk_isAccountInUse() throws Exception {
        var used = create(ada, "Used");
        // Stands in for JRN-02's trades table: a row referencing the account through a foreign key of that name.
        var table = "journal.it_account_refs_" + suffix;
        jdbc.execute("CREATE TABLE " + table + " (account_id UUID NOT NULL, user_id UUID NOT NULL,"
                + " CONSTRAINT trades_account_fk FOREIGN KEY (account_id, user_id)"
                + " REFERENCES journal.trading_accounts (id, user_id))");
        try {
            jdbc.update("INSERT INTO " + table + " VALUES (?, ?)", id(used), ada);

            send(delete(BASE + "/" + id(used)), member(ada), null)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("ACCOUNT_IN_USE"));
        } finally {
            jdbc.execute("DROP TABLE " + table);
        }
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.trading_accounts WHERE id = ?", Integer.class, id(used)))
                .isEqualTo(1);
    }
}
