package com.edgefromzero.identity.role.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.app.SecurityConfig;
import com.edgefromzero.common.error.GlobalExceptionHandler;
import com.edgefromzero.common.error.ProblemResponseWriter;
import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.web.RequestIdFilter;
import com.edgefromzero.common.web.WebSliceSecurityTestConfig;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.role.FakeRoleStore;
import com.edgefromzero.identity.role.application.ChangeRoles;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.identity.token.infrastructure.TokenConfig;
import com.edgefromzero.testsupport.TestKeys;
import com.edgefromzero.testsupport.TestTokens;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * IDN-10 web layer with the real resource-server chain, real tokens, the real {@code ChangeRoles} (so
 * {@code @PreAuthorize} runs) over an in-memory store; the outbox and the audit recorder are mocked boundaries.
 */
@WebMvcTest(controllers = RoleController.class)
@Import({
    SecurityConfig.class,
    TokenConfig.class,
    TestKeys.class,
    WebSliceSecurityTestConfig.RateLimitBeans.class,
    com.edgefromzero.common.web.RateLimitFilter.class, // this test's own boot configuration scans no filter
    GlobalExceptionHandler.class,
    ProblemResponseWriter.class,
    UniqueConstraintErrors.class,
    RequestIdFilter.class,
    RoleController.class,
    ChangeRoles.class,
    RoleControllerTest.Store.class
})
@TestPropertySource(properties = "platform.public-url=https://beta.example.test")
class RoleControllerTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private FakeRoleStore store;

    @MockitoBean
    private OutboxPublisher outbox;

    @MockitoBean
    private AuditRecorder audit;

    private TestTokens tokens;
    private UUID admin;
    private UUID member;

    @BeforeEach
    void setUp() {
        store.clear();
        tokens = new TestTokens(issuer);
        admin = store.add("root", Role.MEMBER, Role.ADMIN);
        member = store.add("bob", Role.MEMBER);
    }

    private String adminToken() {
        return "Bearer " + tokens.of(admin, true, true, Role.MEMBER, Role.ADMIN);
    }

    private org.springframework.test.web.servlet.ResultActions call(UUID id, String token, String body)
            throws Exception {
        var request = put("/api/v1/admin/users/" + id + "/roles")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
        if (token != null) {
            request.header("Authorization", token);
        }
        return mvc.perform(request);
    }

    @Test
    void setRoles_byAdministratorWithMfa_is200AndWritesEventAndAudit() throws Exception {
        call(member, adminToken(), "{\"roles\":[\"MODERATOR\"]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(member.toString()))
                .andExpect(jsonPath("$.roles[0]").value("MEMBER"))
                .andExpect(jsonPath("$.roles[1]").value("MODERATOR"));

        verify(outbox).publish(eq("identity"), eq("identity.user.changed"), eq(1), any());
        verify(audit).record(eq("identity"), any());
    }

    @Test
    void setRoles_unchangedRoles_is200WithoutEventOrAudit() throws Exception {
        call(member, adminToken(), "{\"roles\":[\"MEMBER\"]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles.length()").value(1));

        verifyNoInteractions(outbox, audit);
    }

    @Test
    void setRoles_missingRoles_isValidationFailed() throws Exception {
        call(member, adminToken(), "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void setRoles_unknownRole_isValidationFailed() throws Exception {
        call(member, adminToken(), "{\"roles\":[\"ROOT\"]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(outbox, audit);
    }

    @Test
    void setRoles_blankRoleName_isValidationFailed() throws Exception {
        call(member, adminToken(), "{\"roles\":[\"\"]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void setRoles_byModeratorWithMfa_isForbidden() throws Exception {
        var token = "Bearer " + tokens.of(UUID.randomUUID(), true, true, Role.MEMBER, Role.MODERATOR);

        call(member, token, "{\"roles\":[\"AUTHOR\"]}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        verifyNoInteractions(outbox, audit);
    }

    @Test
    void setRoles_byMember_isForbidden() throws Exception {
        var token = "Bearer " + tokens.of(member, true, false, Role.MEMBER);

        call(member, token, "{\"roles\":[\"ADMIN\"]}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void setRoles_byAdministratorWithoutMfa_isMfaRequired() throws Exception {
        var token = "Bearer " + tokens.of(admin, true, false, Role.MEMBER, Role.ADMIN);

        call(member, token, "{\"roles\":[\"AUTHOR\"]}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));

        verifyNoInteractions(outbox, audit);
    }

    @Test
    void setRoles_withoutToken_isUnauthenticated() throws Exception {
        call(member, null, "{\"roles\":[\"AUTHOR\"]}")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void setRoles_unknownAccount_isNotFound() throws Exception {
        call(UUID.randomUUID(), adminToken(), "{\"roles\":[\"AUTHOR\"]}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void setRoles_removingTheOnlyAdministrator_isLastAdministrator() throws Exception {
        call(admin, adminToken(), "{\"roles\":[\"MEMBER\"]}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_ADMINISTRATOR"));

        verifyNoInteractions(outbox, audit);
    }

    @Test
    void setRoles_notAUuid_isMalformed() throws Exception {
        mvc.perform(put("/api/v1/admin/users/not-a-uuid/roles")
                        .header("Authorization", adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roles\":[]}"))
                .andExpect(status().isBadRequest());
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {}

    static class Store {

        @Bean
        FakeRoleStore fakeRoleStore() {
            return new FakeRoleStore();
        }
    }
}
