package com.edgefromzero.identity.sanction.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import com.edgefromzero.identity.sanction.FakeSanctionStore;
import com.edgefromzero.identity.sanction.application.ManageSanctions;
import com.edgefromzero.identity.session.application.RefreshTokenStore;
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
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * IDN-16 web layer with the real resource-server chain, real tokens and the real {@code ManageSanctions} (so
 * {@code @PreAuthorize} runs) over an in-memory store; the outbox, the audit recorder and the session store are mocked
 * boundaries.
 */
@WebMvcTest(controllers = SanctionController.class)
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
    SanctionController.class,
    ManageSanctions.class,
    SanctionControllerTest.Store.class
})
@TestPropertySource(properties = "platform.public-url=https://beta.example.test")
class SanctionControllerTest {

    private static final String FUTURE = Instant.now().plusSeconds(7 * 86_400).toString();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private FakeSanctionStore store;

    @MockitoBean
    private OutboxPublisher outbox;

    @MockitoBean
    private AuditRecorder audit;

    @MockitoBean
    private RefreshTokenStore sessions;

    private TestTokens tokens;
    private UUID admin;
    private UUID moderator;
    private UUID member;

    @BeforeEach
    void setUp() {
        store.clear();
        tokens = new TestTokens(issuer);
        admin = store.add("root", Role.MEMBER, Role.ADMIN);
        moderator = store.add("mod", Role.MEMBER, Role.MODERATOR);
        member = store.add("bob", Role.MEMBER);
    }

    private String adminToken() {
        return "Bearer " + tokens.of(admin, true, true, Role.MEMBER, Role.ADMIN);
    }

    private String moderatorToken() {
        return "Bearer " + tokens.of(moderator, true, true, Role.MEMBER, Role.MODERATOR);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String token, String body) throws Exception {
        if (token != null) {
            request.header("Authorization", token);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(request);
    }

    private static String body(String reason, String until) {
        return until == null
                ? "{\"reason\":\"%s\"}".formatted(reason)
                : "{\"reason\":\"%s\",\"until\":\"%s\"}".formatted(reason, until);
    }

    private ResultActions ban(UUID id, String token, String body) throws Exception {
        return send(post("/api/v1/admin/users/" + id + "/ban"), token, body);
    }

    private ResultActions unban(UUID id, String token) throws Exception {
        return send(delete("/api/v1/admin/users/" + id + "/ban"), token, null);
    }

    private ResultActions mute(UUID id, String token, String body) throws Exception {
        return send(post("/api/v1/admin/users/" + id + "/mute"), token, body);
    }

    private ResultActions unmute(UUID id, String token) throws Exception {
        return send(delete("/api/v1/admin/users/" + id + "/mute"), token, null);
    }

    @Test
    void ban_byAdministratorWithMfa_is200WithTheSanctionAndWritesEventAndAudit() throws Exception {
        ban(member, adminToken(), body("Spam in the forum", FUTURE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.kind").value("BAN"))
                .andExpect(jsonPath("$.reason").value("Spam in the forum"))
                .andExpect(jsonPath("$.until").value(FUTURE))
                .andExpect(jsonPath("$.issuedBy").value("root"))
                .andExpect(jsonPath("$.issuedAt").exists());

        verify(outbox).publish(eq("identity"), eq("identity.user.banned"), eq(1), any());
        verify(audit).record(eq("identity"), any());
        verify(sessions).revokeAllSessions(eq(member), any());
    }

    @Test
    void ban_withoutEnd_isPermanent() throws Exception {
        ban(member, adminToken(), body("Repeated abuse", null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.until").doesNotExist());
    }

    @Test
    void ban_validationErrors_are400() throws Exception {
        ban(member, adminToken(), "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        ban(member, adminToken(), body("ab", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        ban(member, adminToken(), body("x".repeat(501), null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        ban(member, adminToken(), body("Valid reason", "2020-01-01T00:00:00Z"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(outbox, audit, sessions);
    }

    @Test
    void ban_byModeratorMemberOrWithoutToken_isForbiddenOrUnauthenticated() throws Exception {
        var memberToken = "Bearer " + tokens.of(member, true, false, Role.MEMBER);

        ban(member, moderatorToken(), body("Valid reason", null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        ban(member, memberToken, body("Valid reason", null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        ban(member, null, body("Valid reason", null))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        verifyNoInteractions(outbox, audit, sessions);
    }

    @Test
    void ban_byAdministratorWithoutMfa_isMfaRequired() throws Exception {
        var token = "Bearer " + tokens.of(admin, true, false, Role.MEMBER, Role.ADMIN);

        ban(member, token, body("Valid reason", null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
    }

    @Test
    void ban_unknownAccount_isNotFound() throws Exception {
        ban(UUID.randomUUID(), adminToken(), body("Valid reason", null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void ban_alreadyBanned_is409AlreadyBanned() throws Exception {
        ban(member, adminToken(), body("Valid reason", null)).andExpect(status().isOk());

        ban(member, adminToken(), body("Valid reason", null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_BANNED"));
    }

    @Test
    void ban_yourselfOrAnAdministrator_is409Protected() throws Exception {
        var other = store.add("root2", Role.MEMBER, Role.ADMIN);

        ban(admin, adminToken(), body("Valid reason", null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SANCTION_TARGET_PROTECTED"));
        ban(other, adminToken(), body("Valid reason", null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SANCTION_TARGET_PROTECTED"));
    }

    @Test
    void ban_notAUuid_is400() throws Exception {
        send(post("/api/v1/admin/users/not-a-uuid/ban"), adminToken(), body("Valid reason", null))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unban_activeBan_is204() throws Exception {
        ban(member, adminToken(), body("Valid reason", null)).andExpect(status().isOk());

        unban(member, adminToken()).andExpect(status().isNoContent());
    }

    @Test
    void unban_noActiveBan_isNotFound() throws Exception {
        unban(member, adminToken())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        unban(UUID.randomUUID(), adminToken()).andExpect(status().isNotFound());
    }

    @Test
    void unban_byModeratorOrWithoutToken_isForbiddenOrUnauthenticated() throws Exception {
        unban(member, moderatorToken()).andExpect(status().isForbidden());
        unban(member, null).andExpect(status().isUnauthorized());
    }

    @Test
    void mute_byModeratorWithMfa_is200AndWritesChangedEventAndAudit() throws Exception {
        mute(member, moderatorToken(), body("Heated argument", FUTURE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("MUTE"))
                .andExpect(jsonPath("$.until").value(FUTURE))
                .andExpect(jsonPath("$.issuedBy").value("mod"));

        verify(outbox).publish(eq("identity"), eq("identity.user.changed"), eq(1), any());
        verify(audit).record(eq("identity"), any());
    }

    @Test
    void mute_byAdministrator_is200() throws Exception {
        mute(member, adminToken(), body("Heated argument", FUTURE)).andExpect(status().isOk());
    }

    @Test
    void mute_validationErrors_are400() throws Exception {
        mute(member, moderatorToken(), body("Heated argument", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mute(member, moderatorToken(), body("Heated argument", "2099-01-01T00:00:00Z"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mute(member, moderatorToken(), body("no", FUTURE))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mute(member, moderatorToken(), "{")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

        verifyNoInteractions(outbox, audit);
    }

    @Test
    void mute_byMemberOrWithoutToken_isForbiddenOrUnauthenticated() throws Exception {
        var memberToken = "Bearer " + tokens.of(member, true, false, Role.MEMBER);

        mute(member, memberToken, body("Valid reason", FUTURE))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mute(member, null, body("Valid reason", FUTURE)).andExpect(status().isUnauthorized());
    }

    @Test
    void mute_unknownAccount_isNotFound() throws Exception {
        mute(UUID.randomUUID(), moderatorToken(), body("Valid reason", FUTURE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void mute_alreadyMuted_is409AlreadyMuted() throws Exception {
        mute(member, moderatorToken(), body("Valid reason", FUTURE)).andExpect(status().isOk());

        mute(member, moderatorToken(), body("Valid reason", FUTURE))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_MUTED"));
    }

    @Test
    void mute_staffByModerator_is409Protected() throws Exception {
        mute(admin, moderatorToken(), body("Valid reason", FUTURE))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SANCTION_TARGET_PROTECTED"));
        mute(moderator, moderatorToken(), body("Valid reason", FUTURE))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SANCTION_TARGET_PROTECTED"));
    }

    @Test
    void unmute_activeMute_is204AndWithoutOneIsNotFound() throws Exception {
        unmute(member, moderatorToken()).andExpect(status().isNotFound());
        mute(member, moderatorToken(), body("Valid reason", FUTURE)).andExpect(status().isOk());

        unmute(member, moderatorToken()).andExpect(status().isNoContent());
    }

    @Test
    void unmute_byMember_isForbidden() throws Exception {
        var memberToken = "Bearer " + tokens.of(member, true, false, Role.MEMBER);

        unmute(member, memberToken).andExpect(status().isForbidden());
        unmute(UUID.randomUUID(), moderatorToken()).andExpect(status().isNotFound());
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {}

    static class Store {

        @Bean
        FakeSanctionStore fakeSanctionStore() {
            return new FakeSanctionStore();
        }
    }
}
