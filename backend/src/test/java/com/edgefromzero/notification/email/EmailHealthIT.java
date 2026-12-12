package com.edgefromzero.notification.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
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
 * ADM-06 slice B against PostgreSQL (skipped without Docker): the failed email deliveries list, retry and discard with
 * their cases, masked addresses, no variables, and the audit entries in the notification outbox.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class EmailHealthIT extends PostgresTestBase {

    private static final String BASE = "/api/v1/admin/email-deliveries";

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
        jdbc.update("DELETE FROM notification.email_deliveries");
        admin = UUID.randomUUID();
        base = Instant.now().minusSeconds(3600);
    }

    private UUID plant(String status, String template, Instant at) {
        var id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO notification.email_deliveries (id, to_address, user_id, template_code, variables, sensitive,"
                        + " priority, status, attempts, next_attempt_at, last_error, created_at)"
                        + " VALUES (?, 'alice@example.com', ?, ?, '{\"link\":\"https://x/secret\"}'::jsonb, FALSE,"
                        + " 'NOTIFICATION', ?, 5, ?, 'MailSendException: refused', ?)",
                id,
                UUID.randomUUID(),
                template,
                status,
                Timestamp.from(at),
                Timestamp.from(at));
        return id;
    }

    private UUID plant(String status) {
        return plant(status, "forum-reply", base);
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

    private Map<String, Object> row(UUID id) {
        return jdbc.queryForMap(
                "SELECT status, attempts, next_attempt_at FROM notification.email_deliveries WHERE id = ?", id);
    }

    private String audit(UUID id) {
        return jdbc
                .queryForList(
                        "SELECT payload::text FROM notification.outbox_events WHERE payload->>'targetId' = ?",
                        String.class,
                        id.toString())
                .stream()
                .findFirst()
                .orElse(null);
    }

    @Test
    void listFailedDeliveries_default_listsFailedNewestFirstMaskedWithoutVariables() throws Exception {
        var older = plant("FAILED", "forum-reply", base);
        var newer = plant("FAILED", "digest", base.plusSeconds(5));
        plant("SENT");
        plant("PENDING");

        call(get(BASE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.size").value(25))
                .andExpect(jsonPath("$.items[0].id").value(newer.toString()))
                .andExpect(jsonPath("$.items[1].id").value(older.toString()))
                .andExpect(jsonPath("$.items[0].toAddress").value("a***@example.com"))
                .andExpect(jsonPath("$.items[0].status").value("FAILED"))
                .andExpect(jsonPath("$.items[0].lastError").value("MailSendException: refused"))
                .andExpect(jsonPath("$.items[0].variables").doesNotExist());
    }

    @Test
    void listFailedDeliveries_statusTemplateAndPage_filter() throws Exception {
        plant("FAILED", "forum-reply", base);
        plant("FAILED", "digest", base);
        plant("DISCARDED");
        plant("PENDING");

        call(get(BASE).param("template", "digest"))
                .andExpect(jsonPath("$.total").value(1));
        call(get(BASE).param("status", "DISCARDED"))
                .andExpect(jsonPath("$.total").value(1));
        call(get(BASE).param("status", "PENDING")).andExpect(jsonPath("$.total").value(1));
        call(get(BASE).param("size", "1").param("page", "1"))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void listFailedDeliveries_badStatusOrPage_isValidationFailed() throws Exception {
        call(get(BASE).param("status", "SENT"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        call(get(BASE).param("size", "101")).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        call(get(BASE).param("page", "-1")).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void listFailedDeliveries_moderatorAuthorOrAdminWithoutMfa_isForbidden() throws Exception {
        call(get(BASE), "Bearer " + tokens.of(admin, true, true, Role.MEMBER, Role.MODERATOR))
                .andExpect(status().isForbidden());
        call(get(BASE), "Bearer " + tokens.of(admin, true, true, Role.MEMBER, Role.AUTHOR))
                .andExpect(status().isForbidden());
        call(get(BASE), "Bearer " + tokens.of(admin, true, false, Role.MEMBER, Role.ADMIN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
    }

    @Test
    void retryDelivery_failed_becomesPendingDueNowWithTheAudit() throws Exception {
        var id = plant("FAILED");
        var before = Instant.now().minusSeconds(1);

        call(post(BASE + "/" + id + "/retry"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.attempts").value(0))
                .andExpect(jsonPath("$.toAddress").value("a***@example.com"));

        var row = row(id);
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(row.get("attempts")).isEqualTo(0);
        assertThat(((Timestamp) row.get("next_attempt_at")).toInstant()).isAfter(before);
        assertThat(audit(id))
                .contains("\"action\": \"email-delivery.retried\"", "\"targetType\": \"email-delivery\"")
                .doesNotContain("alice", "secret");
    }

    @Test
    void retryDelivery_notFailedUnknownOrForbidden() throws Exception {
        var pending = plant("PENDING");

        call(post(BASE + "/" + pending + "/retry"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DELIVERY_STATE_INVALID"));
        call(post(BASE + "/" + UUID.randomUUID() + "/retry")).andExpect(status().isNotFound());
        call(post(BASE + "/" + pending + "/retry"), "Bearer " + tokens.of(admin, true, true, Role.MEMBER, Role.AUTHOR))
                .andExpect(status().isForbidden());
        assertThat(audit(pending)).isNull();
    }

    @Test
    void discardDelivery_failed_becomesDiscardedWithTheAudit() throws Exception {
        var id = plant("FAILED");

        call(post(BASE + "/" + id + "/discard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISCARDED"));

        assertThat(row(id).get("status")).isEqualTo("DISCARDED");
        assertThat(audit(id)).contains("\"action\": \"email-delivery.discarded\"");
    }

    @Test
    void discardDelivery_discardedOrUnknown_conflictOrNotFound() throws Exception {
        var discarded = plant("DISCARDED");

        call(post(BASE + "/" + discarded + "/discard"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DELIVERY_STATE_INVALID"));
        call(post(BASE + "/" + UUID.randomUUID() + "/discard")).andExpect(status().isNotFound());
        call(
                        post(BASE + "/" + discarded + "/discard"),
                        "Bearer " + tokens.of(admin, true, false, Role.MEMBER, Role.ADMIN))
                .andExpect(status().isForbidden());
    }
}
