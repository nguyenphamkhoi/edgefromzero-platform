package com.edgefromzero.identity.useradmin.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.app.SecurityConfig;
import com.edgefromzero.common.error.GlobalExceptionHandler;
import com.edgefromzero.common.error.ProblemResponseWriter;
import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.web.RequestIdFilter;
import com.edgefromzero.common.web.WebSliceSecurityTestConfig;
import com.edgefromzero.identity.account.domain.AccountStatus;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.emailverification.application.VerificationReissuer;
import com.edgefromzero.identity.session.application.ManageSessions;
import com.edgefromzero.identity.session.application.RefreshTokenStore;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.identity.token.infrastructure.TokenConfig;
import com.edgefromzero.identity.totp.application.TotpStore;
import com.edgefromzero.identity.useradmin.application.ManageUsers;
import com.edgefromzero.identity.useradmin.application.SearchUsers;
import com.edgefromzero.identity.useradmin.application.UserAdminStore;
import com.edgefromzero.identity.useradmin.application.UserFilter;
import com.edgefromzero.identity.useradmin.application.UserListItem;
import com.edgefromzero.testsupport.TestKeys;
import com.edgefromzero.testsupport.TestTokens;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * ADM-01 web layer with the real resource-server chain, real tokens and the real application services (so
 * {@code @PreAuthorize} runs); the store, the sessions, the factor store, the audit recorder and the verification
 * reissuer are mocked boundaries.
 */
@WebMvcTest(controllers = UserAdminController.class)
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
    UserAdminController.class,
    SearchUsers.class,
    ManageUsers.class
})
@TestPropertySource(properties = "platform.public-url=https://beta.example.test")
class UserAdminControllerTest {

    private static final String BASE = "/api/v1/admin/users";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AccessTokenIssuer issuer;

    @MockitoBean
    private UserAdminStore store;

    @MockitoBean
    private ManageSessions sessions;

    @MockitoBean
    private TotpStore totp;

    @MockitoBean
    private RefreshTokenStore refreshTokens;

    @MockitoBean
    private VerificationReissuer reissuer;

    @MockitoBean
    private AuditRecorder audit;

    private TestTokens tokens;
    private final UUID adminId = UUID.randomUUID();
    private final UUID targetId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
        when(store.findLive(adminId))
                .thenReturn(
                        Optional.of(new UserAdminStore.LiveAccount(adminId, "root", "root@example.com", "Root", true)));
    }

    private void targetExists(boolean verified) {
        when(store.findLive(targetId))
                .thenReturn(Optional.of(
                        new UserAdminStore.LiveAccount(targetId, "bob", "bob@example.com", "Bob", verified)));
    }

    private String adminToken() {
        return "Bearer " + tokens.of(adminId, true, true, Role.MEMBER, Role.ADMIN);
    }

    private String adminWithoutMfaToken() {
        return "Bearer " + tokens.of(adminId, true, false, Role.MEMBER, Role.ADMIN);
    }

    private String moderatorToken() {
        return "Bearer " + tokens.of(UUID.randomUUID(), true, true, Role.MEMBER, Role.MODERATOR);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String token) throws Exception {
        if (token != null) {
            request.header("Authorization", token);
        }
        return mvc.perform(request);
    }

    private static UserListItem item(UUID id) {
        return new UserListItem(
                id,
                "bob@example.com",
                "bob",
                "Bob",
                List.of("MEMBER"),
                "ACTIVE",
                false,
                false,
                Instant.parse("2026-12-01T10:00:00Z"),
                null);
    }

    // --- search ---

    @Test
    void search_byAdministratorWithMfa_returnsThePageAndPassesTheFilters() throws Exception {
        when(store.search(any(), any(), eq(1), eq(10))).thenReturn(List.of(item(targetId)));
        when(store.count(any(), any())).thenReturn(11L);

        send(get(BASE + "?q=Bo&role=MEMBER&status=ACTIVE&sanction=BANNED&page=1&size=10"), adminToken())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(11))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.items[0].handle").value("bob"))
                .andExpect(jsonPath("$.items[0].roles[0]").value("MEMBER"));

        var filter = ArgumentCaptor.forClass(UserFilter.class);
        verify(store).search(filter.capture(), any(), eq(1), eq(10));
        assertThat(filter.getValue())
                .isEqualTo(new UserFilter("Bo", Role.MEMBER, AccountStatus.ACTIVE, UserFilter.ActiveSanction.BANNED));
    }

    @Test
    void search_withoutParameters_usesPageSize25AndNoFilter() throws Exception {
        when(store.search(any(), any(), eq(0), eq(25))).thenReturn(List.of());

        send(get(BASE), adminToken())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(25));
    }

    @Test
    void search_badParameters_are400() throws Exception {
        for (var query : List.of(
                "?q=a", "?role=KING", "?status=BANNED", "?sanction=ANGRY", "?size=101", "?size=0", "?page=-1")) {
            send(get(BASE + query), adminToken())
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }

        verify(store, never()).search(any(), any(), any(Integer.class), any(Integer.class));
    }

    @Test
    void search_byModeratorAdminWithoutMfaOrAnonymous_isForbiddenOrUnauthenticated() throws Exception {
        send(get(BASE), moderatorToken())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        send(get(BASE), adminWithoutMfaToken())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
        send(get(BASE), null).andExpect(status().isUnauthorized());

        verifyNoInteractions(store);
    }

    // --- detail ---

    @Test
    void detail_returnsIdentityDataAndAnEmptyOauthLinkList() throws Exception {
        when(store.find(eq(targetId), any()))
                .thenReturn(Optional.of(
                        new UserAdminStore.Row(item(targetId), Instant.parse("2026-12-01T10:05:00Z"), 2, true)));
        when(sessions.list(targetId, null))
                .thenReturn(List.of(new ManageSessions.MySession(
                        UUID.randomUUID(),
                        "Chrome on Windows",
                        "203.0.113.9",
                        Instant.parse("2026-12-02T10:00:00Z"),
                        Instant.parse("2026-12-03T10:00:00Z"),
                        false)));
        when(totp.isEnabled(targetId)).thenReturn(true);
        when(store.sanctionsOf(eq(targetId), any(), any(Integer.class))).thenReturn(List.of());

        send(get(BASE + "/" + targetId), adminToken())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("bob@example.com"))
                .andExpect(jsonPath("$.emailVerifiedAt").value("2026-12-01T10:05:00Z"))
                .andExpect(jsonPath("$.sessions[0].device").value("Chrome on Windows"))
                .andExpect(jsonPath("$.sessions[0].ip").value("203.0.113.9"))
                .andExpect(jsonPath("$.oauthLinks").isEmpty())
                .andExpect(jsonPath("$.totpEnabled").value(true))
                .andExpect(jsonPath("$.sanctions").isEmpty())
                .andExpect(jsonPath("$.trustLevel").value(2))
                .andExpect(jsonPath("$.trustLevelLocked").value(true));
    }

    @Test
    void detail_unknownAccount_is404AndModeratorIs403() throws Exception {
        when(store.find(eq(targetId), any())).thenReturn(Optional.empty());

        send(get(BASE + "/" + targetId), adminToken())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        send(get(BASE + "/" + targetId), moderatorToken()).andExpect(status().isForbidden());
        send(get(BASE + "/not-a-uuid"), adminToken()).andExpect(status().isBadRequest());
    }

    // --- resend verification ---

    @Test
    void resendVerification_unverifiedAccount_is202ReissuesAndAudits() throws Exception {
        targetExists(false);

        send(post(BASE + "/" + targetId + "/verification-email"), adminToken()).andExpect(status().isAccepted());

        verify(reissuer).reissue(any(), any());
        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(eq("identity"), entry.capture());
        assertThat(entry.getValue().action()).isEqualTo("user.verification-resent");
        assertThat(entry.getValue().actorId()).isEqualTo(adminId);
        assertThat(entry.getValue().targetId()).isEqualTo(targetId.toString());
    }

    @Test
    void resendVerification_verifiedAccount_is409AlreadyVerified() throws Exception {
        targetExists(true);

        send(post(BASE + "/" + targetId + "/verification-email"), adminToken())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_VERIFIED"));

        verifyNoInteractions(reissuer, audit);
    }

    @Test
    void resendVerification_unknownAccountOrModerator_is404Or403() throws Exception {
        when(store.findLive(targetId)).thenReturn(Optional.empty());

        send(post(BASE + "/" + targetId + "/verification-email"), adminToken()).andExpect(status().isNotFound());
        send(post(BASE + "/" + targetId + "/verification-email"), moderatorToken())
                .andExpect(status().isForbidden());
        send(post(BASE + "/" + targetId + "/verification-email"), adminWithoutMfaToken())
                .andExpect(status().isForbidden());

        verifyNoInteractions(reissuer, audit);
    }

    // --- reset TOTP ---

    @Test
    void resetTotp_enabledFactor_is204DeletesRevokesSessionsAndAudits() throws Exception {
        targetExists(true);
        when(totp.isEnabled(targetId)).thenReturn(true);
        when(refreshTokens.revokeAllSessions(eq(targetId), any())).thenReturn(2);

        send(delete(BASE + "/" + targetId + "/totp"), adminToken()).andExpect(status().isNoContent());

        verify(totp).delete(targetId);
        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(eq("identity"), entry.capture());
        assertThat(entry.getValue().action()).isEqualTo("user.totp-reset");
        assertThat(entry.getValue().after()).containsEntry("revokedSessions", 2);
    }

    @Test
    void resetTotp_noFactor_is409TotpNotEnabled() throws Exception {
        targetExists(true);
        when(totp.isEnabled(targetId)).thenReturn(false);

        send(delete(BASE + "/" + targetId + "/totp"), adminToken())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TOTP_NOT_ENABLED"));

        verify(totp, never()).delete(any());
        verifyNoInteractions(audit);
    }

    @Test
    void resetTotp_unknownAccountOrNotAdminWithMfa_is404Or403() throws Exception {
        when(store.findLive(targetId)).thenReturn(Optional.empty());

        send(delete(BASE + "/" + targetId + "/totp"), adminToken()).andExpect(status().isNotFound());
        send(delete(BASE + "/" + targetId + "/totp"), moderatorToken()).andExpect(status().isForbidden());
        send(delete(BASE + "/" + targetId + "/totp"), adminWithoutMfaToken()).andExpect(status().isForbidden());

        verify(totp, never()).delete(any());
    }

    // --- revoke sessions ---

    @Test
    void revokeSessions_is204AndAuditsWithTheAdministratorAsActor() throws Exception {
        targetExists(true);
        when(refreshTokens.revokeAllSessions(eq(targetId), any())).thenReturn(3);

        send(delete(BASE + "/" + targetId + "/sessions"), adminToken()).andExpect(status().isNoContent());

        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(eq("identity"), entry.capture());
        assertThat(entry.getValue().action()).isEqualTo("session.all-revoked");
        assertThat(entry.getValue().actorId()).isEqualTo(adminId);
        assertThat(entry.getValue().targetId()).isEqualTo(targetId.toString());
    }

    @Test
    void revokeSessions_unknownAccountOrNotAdminWithMfa_is404Or403() throws Exception {
        when(store.findLive(targetId)).thenReturn(Optional.empty());

        send(delete(BASE + "/" + targetId + "/sessions"), adminToken()).andExpect(status().isNotFound());
        send(delete(BASE + "/" + targetId + "/sessions"), moderatorToken()).andExpect(status().isForbidden());
        send(delete(BASE + "/" + targetId + "/sessions"), adminWithoutMfaToken())
                .andExpect(status().isForbidden());

        verifyNoInteractions(refreshTokens, audit);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {}
}
