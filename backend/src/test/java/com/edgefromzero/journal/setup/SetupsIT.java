package com.edgefromzero.journal.setup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.journal.setup.application.SetupStore;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * JRN-04 slice A against PostgreSQL (skipped without Docker): the five endpoints with their cases, the owner check (also
 * for an Administrator's token), the rule order, retire and reactivate, the name clash under concurrency, the refusal
 * of a Setup in use through {@code trades_setup_fk}, and the store methods of the data export and account deletion.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class SetupsIT extends PostgresTestBase {

    private static final String BASE = "/api/v1/journal/setups";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private SetupStore store;

    private TestTokens tokens;
    private UUID ada;
    private UUID bob;

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
        ada = UUID.randomUUID();
        bob = UUID.randomUUID();
    }

    private String bearer(UUID member) {
        return "Bearer " + tokens.of(member, true, false, Role.MEMBER);
    }

    /** A Member and Administrator who passed the second factor: holds every permission, JOURNAL_USE included. */
    private String adminBearer(UUID account) {
        return "Bearer " + tokens.of(account, true, true, Role.MEMBER, Role.ADMIN);
    }

    /** A Member whose email is not verified: no JOURNAL_USE. */
    private String unverifiedBearer(UUID member) {
        return "Bearer " + tokens.of(member, false, false, Role.MEMBER);
    }

    private static Map<String, Object> body(String name, List<String> rules) {
        var body = new LinkedHashMap<String, Object>();
        body.put("name", name);
        body.put("description", "Plain text description");
        body.put("timeframes", List.of("H1", "M15"));
        body.put("rules", rules);
        body.put("confluences", List.of("Asian range", "Volume spike"));
        return body;
    }

    private static Map<String, Object> update(Map<String, Object> fields, boolean active, long version) {
        var body = new LinkedHashMap<>(fields);
        body.put("active", active);
        body.put("version", version);
        return body;
    }

    private ResultActions create(String bearer, Map<String, Object> body) throws Exception {
        return mvc.perform(post(BASE)
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    private ResultActions put(String bearer, UUID id, Map<String, Object> body) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(BASE + "/" + id)
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    private UUID created(UUID member, String name) throws Exception {
        var answer = create(bearer(member), body(name, List.of("one", "two")))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return UUID.fromString(json.readTree(answer).get("id").asText());
    }

    // POST

    @Test
    void createSetup_validFields_isCreatedActiveWithTrimmedTextsAndRulesInOrder() throws Exception {
        var request = body("  London breakout  ", List.of("Wait for the range", " Break and close ", "Retest"));

        create(bearer(ada), request)
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(jsonPath("$.name").value("London breakout"))
                .andExpect(jsonPath("$.description").value("Plain text description"))
                .andExpect(jsonPath("$.timeframes[0]").value("M15"))
                .andExpect(jsonPath("$.timeframes[1]").value("H1"))
                .andExpect(jsonPath("$.rules[0]").value("Wait for the range"))
                .andExpect(jsonPath("$.rules[1]").value("Break and close"))
                .andExpect(jsonPath("$.rules[2]").value("Retest"))
                .andExpect(jsonPath("$.confluences[1]").value("Volume spike"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.version").value(0));

        var row = jdbc.queryForMap(
                "SELECT user_id, created_by, rules::text AS rules FROM journal.setups WHERE user_id = ?", ada);
        assertThat(row.get("created_by")).isEqualTo(ada.toString());
        assertThat(row.get("rules")).isEqualTo("[\"Wait for the range\", \"Break and close\", \"Retest\"]");
    }

    @Test
    void createSetup_brokenFields_isValidationFailed() throws Exception {
        var noTimeframe = body("A", List.of());
        noTimeframe.put("timeframes", List.of());
        var duplicateTimeframe = body("A", List.of());
        duplicateTimeframe.put("timeframes", List.of("H1", "H1"));
        var unknownTimeframe = body("A", List.of());
        unknownTimeframe.put("timeframes", List.of("H2"));
        var longDescription = body("A", List.of());
        longDescription.put("description", "d".repeat(2001));
        var missingRules = body("A", List.of());
        missingRules.remove("rules");
        var tooManyConfluences = body("A", List.of());
        tooManyConfluences.put("confluences", java.util.Collections.nCopies(21, "c"));

        for (var broken : List.of(
                body(" ", List.of()),
                body("n".repeat(61), List.of()),
                body("A", java.util.Collections.nCopies(21, "rule")),
                body("A", List.of("r".repeat(201))),
                body("A", List.of("ok", " ")),
                noTimeframe,
                duplicateTimeframe,
                unknownTimeframe,
                longDescription,
                missingRules,
                tooManyConfluences)) {
            create(bearer(ada), broken)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM journal.setups WHERE user_id = ?", Long.class, ada))
                .isZero();
    }

    @Test
    void createSetup_nameTheMemberUses_isNameTaken_anotherMemberMayUseIt() throws Exception {
        created(ada, "Pullback");

        create(bearer(ada), body("Pullback", List.of()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SETUP_NAME_TAKEN"));
        create(bearer(bob), body("Pullback", List.of())).andExpect(status().isCreated());
    }

    @Test
    void createSetup_sameNameFromTwoThreadsAtOnce_createsOneAndAnswersNameTakenToTheOther() throws Exception {
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(4);
        try {
            var calls = new ArrayList<Future<Integer>>();
            for (var i = 0; i < 4; i++) {
                Callable<Integer> call = () -> {
                    start.await();
                    return create(bearer(ada), body("Race", List.of()))
                            .andReturn()
                            .getResponse()
                            .getStatus();
                };
                calls.add(pool.submit(call));
            }
            start.countDown();
            var statuses = new ArrayList<Integer>();
            for (var call : calls) {
                statuses.add(call.get());
            }

            assertThat(statuses).containsOnly(201, 409);
            assertThat(statuses).filteredOn(s -> s == 201).hasSize(1);
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM journal.setups WHERE user_id = ? AND name = 'Race'", Long.class, ada))
                .isEqualTo(1);
    }

    @Test
    void createSetup_withoutJournalUse_isForbidden() throws Exception {
        create(unverifiedBearer(ada), body("A", List.of()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void createSetup_anonymous_isUnauthenticated() throws Exception {
        mvc.perform(post(BASE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(body("A", List.of()))))
                .andExpect(status().isUnauthorized());
    }

    // GET list

    @Test
    void listMySetups_filters_answerTheOwnersSetupsByNameWithTotals() throws Exception {
        var zulu = created(ada, "zulu");
        created(ada, "Alpha");
        var mike = created(ada, "mike");
        created(bob, "Bob's own");
        put(bearer(ada), mike, update(body("mike", List.of()), false, 0)).andExpect(status().isOk());

        mvc.perform(get(BASE).header("Authorization", bearer(ada)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.items[0].name").value("Alpha"))
                .andExpect(jsonPath("$.items[1].id").value(zulu.toString()))
                .andExpect(jsonPath("$.items[1].rules[0]").value("one"));
        mvc.perform(get(BASE).param("active", "false").header("Authorization", bearer(ada)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("mike"))
                .andExpect(jsonPath("$.items[0].active").value(false));
        mvc.perform(get(BASE)
                        .param("active", "all")
                        .param("page", "1")
                        .param("size", "2")
                        .header("Authorization", bearer(ada)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].name").value("zulu"));
    }

    @Test
    void listMySetups_badFilterOrPage_isValidationFailed() throws Exception {
        for (var params :
                List.of(Map.of("active", "yes"), Map.of("size", "0"), Map.of("size", "101"), Map.of("page", "-1"))) {
            var request = get(BASE).header("Authorization", bearer(ada));
            params.forEach(request::param);
            mvc.perform(request)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
    }

    @Test
    void listMySetups_withoutJournalUse_isForbidden() throws Exception {
        mvc.perform(get(BASE).header("Authorization", unverifiedBearer(ada))).andExpect(status().isForbidden());
    }

    @Test
    void listMySetups_administratorsToken_seesOnlyTheirOwnSetups() throws Exception {
        created(bob, "Bob's setup");
        var admin = UUID.randomUUID();

        mvc.perform(get(BASE).param("active", "all").header("Authorization", adminBearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
    }

    // GET one

    @Test
    void getMySetup_own_isAnswered() throws Exception {
        var id = created(ada, "Pullback");

        mvc.perform(get(BASE + "/" + id).header("Authorization", bearer(ada)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.name").value("Pullback"))
                .andExpect(jsonPath("$.rules[1]").value("two"));
    }

    @Test
    void getMySetup_anotherMembersOrUnknown_isNotFound_alsoForAnAdministrator() throws Exception {
        var bobs = created(bob, "Bob's setup");

        for (var bearer : List.of(bearer(ada), adminBearer(UUID.randomUUID()))) {
            mvc.perform(get(BASE + "/" + bobs).header("Authorization", bearer))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("SETUP_NOT_FOUND"));
        }
        mvc.perform(get(BASE + "/" + UUID.randomUUID()).header("Authorization", bearer(ada)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SETUP_NOT_FOUND"));
    }

    @Test
    void getMySetup_withoutJournalUse_isForbidden() throws Exception {
        var id = created(ada, "Pullback");

        mvc.perform(get(BASE + "/" + id).header("Authorization", unverifiedBearer(ada)))
                .andExpect(status().isForbidden());
    }

    // PUT

    @Test
    void updateSetup_reorderedRules_keepsTheNewOrderAndRaisesTheVersion() throws Exception {
        var id = created(ada, "Pullback");
        var fields = body("Pullback v2", List.of("two", "three", "one"));

        put(bearer(ada), id, update(fields, true, 0))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(jsonPath("$.name").value("Pullback v2"))
                .andExpect(jsonPath("$.rules[0]").value("two"))
                .andExpect(jsonPath("$.rules[1]").value("three"))
                .andExpect(jsonPath("$.rules[2]").value("one"))
                .andExpect(jsonPath("$.version").value(1));

        mvc.perform(get(BASE + "/" + id).header("Authorization", bearer(ada)))
                .andExpect(jsonPath("$.rules[0]").value("two"))
                .andExpect(jsonPath("$.version").value(1));
        assertThat(jdbc.queryForObject("SELECT updated_by FROM journal.setups WHERE id = ?", String.class, id))
                .isEqualTo(ada.toString());
    }

    @Test
    void updateSetup_retireThenReactivate_isKeptAndListedByItsState() throws Exception {
        var id = created(ada, "Pullback");
        var fields = body("Pullback", List.of("one", "two"));

        put(bearer(ada), id, update(fields, false, 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        mvc.perform(get(BASE).header("Authorization", bearer(ada)))
                .andExpect(jsonPath("$.total").value(0));

        put(bearer(ada), id, update(fields, true, 1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.version").value(2));
        mvc.perform(get(BASE).header("Authorization", bearer(ada)))
                .andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void updateSetup_nothingChanged_writesNothing() throws Exception {
        var id = created(ada, "Pullback");

        put(bearer(ada), id, update(body("Pullback", List.of("one", "two")), true, 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void updateSetup_brokenFieldsOrMissingVersion_isValidationFailed() throws Exception {
        var id = created(ada, "Pullback");
        var noVersion = update(body("Pullback", List.of()), true, 0);
        noVersion.remove("version");

        put(bearer(ada), id, update(body("", List.of()), true, 0))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        put(bearer(ada), id, noVersion)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void updateSetup_anotherMembersOrUnknown_isNotFound_alsoForAnAdministrator() throws Exception {
        var bobs = created(bob, "Bob's setup");
        var fields = update(body("Taken over", List.of()), true, 0);

        put(bearer(ada), bobs, fields)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SETUP_NOT_FOUND"));
        put(adminBearer(UUID.randomUUID()), bobs, fields)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SETUP_NOT_FOUND"));
        put(bearer(ada), UUID.randomUUID(), fields).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT name FROM journal.setups WHERE id = ?", String.class, bobs))
                .isEqualTo("Bob's setup");
    }

    @Test
    void updateSetup_nameOfAnotherOwnSetup_isNameTaken() throws Exception {
        created(ada, "Breakout");
        var id = created(ada, "Pullback");

        put(bearer(ada), id, update(body("Breakout", List.of()), true, 0))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SETUP_NAME_TAKEN"));
    }

    @Test
    void updateSetup_staleVersion_isConflict() throws Exception {
        var id = created(ada, "Pullback");
        put(bearer(ada), id, update(body("Pullback", List.of("changed")), true, 0))
                .andExpect(status().isOk());

        put(bearer(ada), id, update(body("Pullback", List.of("mine")), true, 0))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    void updateSetup_withoutJournalUse_isForbidden() throws Exception {
        var id = created(ada, "Pullback");

        put(unverifiedBearer(ada), id, update(body("Pullback", List.of()), true, 0))
                .andExpect(status().isForbidden());
    }

    // DELETE

    @Test
    void deleteSetup_unused_isDeleted() throws Exception {
        var id = created(ada, "Pullback");

        mvc.perform(delete(BASE + "/" + id).header("Authorization", bearer(ada)))
                .andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM journal.setups WHERE id = ?", Long.class, id))
                .isZero();
        mvc.perform(delete(BASE + "/" + id).header("Authorization", bearer(ada)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SETUP_NOT_FOUND"));
    }

    @Test
    void deleteSetup_anotherMembers_isNotFound_alsoForAnAdministrator() throws Exception {
        var bobs = created(bob, "Bob's setup");

        mvc.perform(delete(BASE + "/" + bobs).header("Authorization", bearer(ada)))
                .andExpect(status().isNotFound());
        mvc.perform(delete(BASE + "/" + bobs).header("Authorization", adminBearer(UUID.randomUUID())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SETUP_NOT_FOUND"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM journal.setups WHERE id = ?", Long.class, bobs))
                .isEqualTo(1);
    }

    /**
     * {@code journal.trades} comes with JRN-02; a stand-in table with the same foreign key name ({@code trades_setup_fk},
     * composite on the owner) shows the translation. JRN-02 tests it against the real table.
     */
    @Test
    void deleteSetup_referencedThroughTradesSetupFk_isInUse() throws Exception {
        var id = created(ada, "Pullback");
        var table = "journal.it_setup_refs_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute(
                "CREATE TABLE " + table + " (id UUID PRIMARY KEY, user_id UUID NOT NULL, setup_id UUID NOT NULL,"
                        + " CONSTRAINT trades_setup_fk FOREIGN KEY (setup_id, user_id) REFERENCES journal.setups (id, user_id))");
        try {
            jdbc.update("INSERT INTO " + table + " VALUES (?, ?, ?)", UUID.randomUUID(), ada, id);

            mvc.perform(delete(BASE + "/" + id).header("Authorization", bearer(ada)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("SETUP_IN_USE"));

            assertThat(jdbc.queryForObject("SELECT count(*) FROM journal.setups WHERE id = ?", Long.class, id))
                    .isEqualTo(1);
        } finally {
            jdbc.execute("DROP TABLE " + table);
        }
    }

    @Test
    void deleteSetup_withoutJournalUse_isForbidden() throws Exception {
        var id = created(ada, "Pullback");

        mvc.perform(delete(BASE + "/" + id).header("Authorization", unverifiedBearer(ada)))
                .andExpect(status().isForbidden());
    }

    // Store methods for the data export and the account deletion (wired by the orchestrator after JRN-01)

    @Test
    void findAllOfAndDeleteAllOf_touchOnlyTheOwnersSetups() throws Exception {
        created(ada, "beta");
        created(ada, "Alpha");
        var bobs = created(bob, "Bob's setup");

        assertThat(store.findAllOf(ada)).extracting(s -> s.details().name()).containsExactly("Alpha", "beta");

        assertThat(store.deleteAllOf(ada)).isEqualTo(2);
        assertThat(store.findAllOf(ada)).isEmpty();
        assertThat(store.findAllOf(bob)).extracting(s -> s.id()).containsExactly(bobs);
    }
}
