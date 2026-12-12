package com.edgefromzero.admin.eventhealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasLength;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.event.EventSchemas;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * ADM-06 slice A against PostgreSQL (skipped without Docker): the four Dead letter endpoints with their cases, the
 * permission and MFA checks, and the audit entry in the Dead letter's own outbox (none in admin's).
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class DeadLetterAdminIT extends PostgresTestBase {

    private static final String BASE = "/api/v1/admin/dead-letters";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    private TestTokens tokens;
    private UUID admin;
    private Instant base;

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
        EventSchemas.ALL.forEach(s -> jdbc.update("DELETE FROM " + s + ".event_dead_letters"));
        admin = account();
        base = Instant.now().minusSeconds(3600);
    }

    private UUID account() {
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        var handle = "adm" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email, handle,"
                        + " display_name, status, email_verified_at, trust_level) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?,"
                        + " 'Admin', 'ACTIVE', ?, 0)",
                id,
                now,
                now,
                handle + "@example.com",
                handle,
                now);
        return id;
    }

    private UUID plant(String schema, String status, boolean sensitive, Instant at) {
        var id = UUID.randomUUID();
        var eventId = UUID.randomUUID();
        var envelope = sensitive
                ? null
                : "{\"eventId\":\"" + eventId + "\",\"type\":\"x.y.happened\",\"version\":1,\"occurredAt\":\"" + at
                        + "\",\"producer\":\"" + schema + "\",\"payload\":{\"postId\":\"7\"}}";
        jdbc.update(
                "INSERT INTO " + schema + ".event_dead_letters (id, event_id, subscriber, event_type, envelope, error,"
                        + " status, created_at, updated_at) VALUES (?, ?, 'x.sub', 'x.y.happened', CAST(? AS JSONB),"
                        + " ?, ?, ?, ?)",
                id,
                eventId,
                envelope,
                "IllegalStateException: " + "e".repeat(700),
                status,
                Timestamp.from(at),
                Timestamp.from(at));
        return id;
    }

    private UUID plant(String schema, String status) {
        return plant(schema, status, false, base);
    }

    private String adminToken() {
        return "Bearer " + tokens.of(admin, true, true, Role.MEMBER, Role.ADMIN);
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String token) throws Exception {
        return mvc.perform(request.header("Authorization", token));
    }

    private ResultActions call(MockHttpServletRequestBuilder request) throws Exception {
        return call(request, adminToken());
    }

    private int outboxRows(String schema, UUID id) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM " + schema + ".outbox_events WHERE payload->>'targetId' = ?",
                Integer.class,
                id.toString());
    }

    @Test
    void listDeadLetters_rowsInEverySchema_appearWithTheirModuleAndCutErrors() throws Exception {
        for (var i = 0; i < EventSchemas.ALL.size(); i++) {
            plant(EventSchemas.ALL.get(i), "DEAD", false, base.plusSeconds(i));
        }

        call(get(BASE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(6))
                .andExpect(jsonPath("$.size").value(25))
                .andExpect(jsonPath("$.items[0].module").value("admin"))
                .andExpect(jsonPath("$.items[5].module").value("identity"))
                .andExpect(jsonPath("$.items[0].status").value("DEAD"))
                .andExpect(jsonPath("$.items[0].sensitive").value(false))
                .andExpect(jsonPath("$.items[0].error").value(hasLength(500)))
                .andExpect(jsonPath("$.items[0].envelope").doesNotExist());
    }

    @Test
    void listDeadLetters_moduleStatusAndPage_filter() throws Exception {
        plant("forum", "DEAD");
        plant("forum", "REDRIVEN");
        plant("content", "REDRIVEN");

        call(get(BASE).param("module", "forum"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1));
        call(get(BASE).param("status", "REDRIVEN").param("size", "1").param("page", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void listDeadLetters_badFilterOrPage_isValidationFailed() throws Exception {
        call(get(BASE).param("size", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        call(get(BASE).param("status", "GONE")).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        call(get(BASE).param("module", "billing")).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void listDeadLetters_moderatorAuthorOrAdminWithoutMfa_isForbidden() throws Exception {
        call(get(BASE), "Bearer " + tokens.of(admin, true, true, Role.MEMBER, Role.MODERATOR))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        call(get(BASE), "Bearer " + tokens.of(admin, true, true, Role.MEMBER, Role.AUTHOR))
                .andExpect(status().isForbidden());
        call(get(BASE), "Bearer " + tokens.of(admin, true, false, Role.MEMBER, Role.ADMIN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
    }

    @Test
    void viewDeadLetter_found_hasFullErrorAndEnvelope() throws Exception {
        var id = plant("forum", "DEAD");
        var sensitive = plant("identity", "DEAD", true, base);

        call(get(BASE + "/forum/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.error").value(hasLength(723)))
                .andExpect(jsonPath("$.envelope.payload.postId").value("7"));
        call(get(BASE + "/identity/" + sensitive))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sensitive").value(true))
                .andExpect(jsonPath("$.envelope").doesNotExist());
    }

    @Test
    void viewDeadLetter_unknownIdOrModuleOrWrongModule_isNotFound() throws Exception {
        var id = plant("forum", "DEAD");

        call(get(BASE + "/forum/" + UUID.randomUUID())).andExpect(status().isNotFound());
        call(get(BASE + "/billing/" + id)).andExpect(status().isNotFound());
        call(get(BASE + "/content/" + id)).andExpect(status().isNotFound());
    }

    @Test
    void redriveDeadLetter_dead_setsRedriveWithTheAuditInTheModulesOutboxOnly() throws Exception {
        var id = plant("forum", "DEAD");

        call(post(BASE + "/forum/" + id + "/redrive"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REDRIVE"))
                .andExpect(jsonPath("$.error").value(hasLength(500)));

        assertThat(outboxRows("forum", id)).isEqualTo(1);
        assertThat(outboxRows("admin", id)).isZero();
        var payload = jdbc.queryForObject(
                "SELECT payload::text FROM forum.outbox_events WHERE payload->>'targetId' = ?",
                String.class,
                id.toString());
        assertThat(payload)
                .contains("\"action\": \"dead-letter.redriven\"", "\"actorId\": \"" + admin + "\"")
                .contains("\"eventType\": \"x.y.happened\"");
    }

    @Test
    void redriveDeadLetter_conflictsAndNotFound() throws Exception {
        var redrive = plant("content", "REDRIVE");
        var sensitive = plant("identity", "DEAD", true, base);

        call(post(BASE + "/content/" + redrive + "/redrive"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DEAD_LETTER_STATE_INVALID"));
        call(post(BASE + "/identity/" + sensitive + "/redrive"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DEAD_LETTER_NOT_REDRIVABLE"));
        call(post(BASE + "/content/" + UUID.randomUUID() + "/redrive")).andExpect(status().isNotFound());
        call(post(BASE + "/billing/" + redrive + "/redrive")).andExpect(status().isNotFound());
        call(
                        post(BASE + "/content/" + redrive + "/redrive"),
                        "Bearer " + tokens.of(admin, true, true, Role.MEMBER, Role.MODERATOR))
                .andExpect(status().isForbidden());
    }

    @Test
    void redriveDeadLetter_twoAtOnce_one200One409() throws Exception {
        var id = plant("journal", "DEAD");
        var token = adminToken();
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var calls = new ArrayList<Callable<Integer>>();
            for (var i = 0; i < 2; i++) {
                calls.add(() -> {
                    start.await();
                    return call(post(BASE + "/journal/" + id + "/redrive"), token)
                            .andReturn()
                            .getResponse()
                            .getStatus();
                });
            }
            var futures = calls.stream().map(pool::submit).toList();
            start.countDown();
            var statuses = new ArrayList<Integer>();
            for (var f : futures) {
                statuses.add(f.get());
            }

            assertThat(statuses).containsExactlyInAnyOrder(200, 409);
            assertThat(outboxRows("journal", id)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void discardDeadLetter_dead_deletesTheRowWithTheAudit() throws Exception {
        var id = plant("admin", "DEAD");

        call(delete(BASE + "/admin/" + id)).andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM admin.event_dead_letters WHERE id = ?", Integer.class, id))
                .isZero();
        assertThat(outboxRows("admin", id)).isEqualTo(1);
    }

    @Test
    void discardDeadLetter_redriveRowUnknownOrForbidden() throws Exception {
        var id = plant("notification", "REDRIVE");

        call(delete(BASE + "/notification/" + id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DEAD_LETTER_STATE_INVALID"));
        call(delete(BASE + "/notification/" + UUID.randomUUID())).andExpect(status().isNotFound());
        call(delete(BASE + "/notification/" + id), "Bearer " + tokens.of(admin, true, false, Role.MEMBER, Role.ADMIN))
                .andExpect(status().isForbidden());
    }
}
