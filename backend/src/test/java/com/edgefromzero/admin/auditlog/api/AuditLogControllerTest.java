package com.edgefromzero.admin.auditlog.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.admin.auditlog.FakeAuditLogStore;
import com.edgefromzero.admin.auditlog.application.AuditLogQuery;
import com.edgefromzero.admin.auditlog.domain.AuditRecord;
import com.edgefromzero.app.SecurityConfig;
import com.edgefromzero.common.error.GlobalExceptionHandler;
import com.edgefromzero.common.error.ProblemResponseWriter;
import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.common.web.RequestIdFilter;
import com.edgefromzero.common.web.WebSliceSecurityTestConfig;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.identity.token.infrastructure.TokenConfig;
import com.edgefromzero.testsupport.TestKeys;
import com.edgefromzero.testsupport.TestTokens;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** ADM-02 web layer: real resource-server chain and tokens, real {@code AuditLogQuery} over an in-memory store. */
@WebMvcTest(controllers = AuditLogController.class)
@Import({
    SecurityConfig.class,
    TokenConfig.class,
    TestKeys.class,
    WebSliceSecurityTestConfig.RateLimitBeans.class,
    com.edgefromzero.common.web.RateLimitFilter.class,
    GlobalExceptionHandler.class,
    ProblemResponseWriter.class,
    UniqueConstraintErrors.class,
    RequestIdFilter.class,
    AuditLogController.class,
    AuditLogQuery.class,
    AuditLogControllerTest.Store.class
})
class AuditLogControllerTest {

    private static final Instant T1 = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant T2 = Instant.parse("2026-12-02T10:00:00Z");
    private static final Instant T3 = Instant.parse("2026-12-03T10:00:00Z");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private FakeAuditLogStore store;

    private TestTokens tokens;
    private final UUID actor = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
        store.rows.clear();
        store.insertIfAbsent(row(T1, actor, "user.banned", "user", "1", "{\"status\":\"ACTIVE\"}"));
        store.insertIfAbsent(row(T2, null, "post.published", "post", "2", null));
        store.insertIfAbsent(row(T3, actor, "user.roles-changed", "user", "3", null));
    }

    private static AuditRecord row(Instant at, UUID actorId, String action, String type, String id, String before) {
        return new AuditRecord(
                UUID.randomUUID(),
                UUID.randomUUID(),
                at,
                actorId,
                "root",
                action,
                type,
                id,
                "203.0.113.9",
                before,
                null,
                "identity");
    }

    private String admin() {
        return "Bearer " + tokens.of(UUID.randomUUID(), true, true, Role.MEMBER, Role.ADMIN);
    }

    private ResultActions call(String query, String token) throws Exception {
        var request = get("/api/v1/admin/audit-log" + query);
        if (token != null) {
            request.header("Authorization", token);
        }
        return mvc.perform(request);
    }

    @Test
    void list_noFilter_returnsAllNewestFirst() throws Exception {
        call("", admin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(50))
                .andExpect(jsonPath("$.items[0].action").value("user.roles-changed"))
                .andExpect(jsonPath("$.items[2].action").value("user.banned"))
                .andExpect(jsonPath("$.items[2].before.status").value("ACTIVE"))
                .andExpect(jsonPath("$.items[2].module").value("identity"))
                .andExpect(jsonPath("$.items[1].before").doesNotExist());
    }

    @Test
    void list_byActor_returnsOnlyThatActor() throws Exception {
        call("?actorId=" + actor, admin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2));
    }

    @Test
    void list_byAction_returnsOnlyThatAction() throws Exception {
        call("?action=post.published", admin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].targetId").value("2"));
    }

    @Test
    void list_byTarget_returnsOnlyThatTarget() throws Exception {
        call("?targetType=user&targetId=3", admin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].action").value("user.roles-changed"));
    }

    @Test
    void list_byDateRange_returnsRowsInRange() throws Exception {
        call("?from=2026-12-02T00:00:00Z&to=2026-12-02T23:59:59Z", admin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].action").value("post.published"));
    }

    @Test
    void list_secondPage_returnsRemainder() throws Exception {
        call("?size=2&page=1", admin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.total").value(3));
    }

    @Test
    void list_sizeOver100_isValidationFailed() throws Exception {
        call("?size=101", admin())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void list_size100_isAccepted() throws Exception {
        call("?size=100", admin()).andExpect(status().isOk());
    }

    @Test
    void list_fromAfterTo_isValidationFailed() throws Exception {
        call("?from=2026-12-03T00:00:00Z&to=2026-12-01T00:00:00Z", admin())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void list_malformedInstant_isBadRequest() throws Exception {
        call("?from=yesterday", admin()).andExpect(status().isBadRequest());
    }

    @Test
    void list_byModeratorWithMfa_isForbidden() throws Exception {
        var token = "Bearer " + tokens.of(UUID.randomUUID(), true, true, Role.MEMBER, Role.MODERATOR);

        call("", token)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void list_byAdministratorWithoutMfa_isMfaRequired() throws Exception {
        var token = "Bearer " + tokens.of(UUID.randomUUID(), true, false, Role.MEMBER, Role.ADMIN);

        call("", token)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
    }

    @Test
    void list_withoutToken_isUnauthenticated() throws Exception {
        call("", null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {}

    static class Store {

        @Bean
        FakeAuditLogStore fakeAuditLogStore() {
            return new FakeAuditLogStore();
        }
    }
}
