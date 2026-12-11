package com.edgefromzero.identity.session.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.app.SecurityConfig;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.GlobalExceptionHandler;
import com.edgefromzero.common.error.ProblemResponseWriter;
import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.common.web.RateLimitFilter;
import com.edgefromzero.common.web.RequestIdFilter;
import com.edgefromzero.common.web.WebSliceSecurityTestConfig;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.session.application.EndSession;
import com.edgefromzero.identity.session.application.ManageSessions;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.identity.token.infrastructure.TokenConfig;
import com.edgefromzero.testsupport.TestKeys;
import com.edgefromzero.testsupport.TestTokens;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** IDN-14 web layer only, no Docker: {@code GET} and {@code DELETE /me/sessions/{id}} with the real security chain. */
@WebMvcTest(controllers = MySessionsController.class)
@Import({
    SecurityConfig.class,
    TokenConfig.class,
    TestKeys.class,
    WebSliceSecurityTestConfig.RateLimitBeans.class,
    RateLimitFilter.class,
    GlobalExceptionHandler.class,
    ProblemResponseWriter.class,
    UniqueConstraintErrors.class,
    RequestIdFilter.class,
    MySessionsController.class
})
class MySessionsControllerTest {

    private static final Instant AT = Instant.parse("2026-12-10T10:00:00Z");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AccessTokenIssuer issuer;

    @MockitoBean
    private ManageSessions manageSessions;

    @MockitoBean
    private EndSession endSession;

    private String auth(UUID userId, UUID sessionId) {
        return "Bearer " + new TestTokens(issuer).ofSession(userId, sessionId, Role.MEMBER);
    }

    @Test
    void list_authenticated_returnsTheSessionsWithTheCurrentFlag() throws Exception {
        var userId = UUID.randomUUID();
        var sid = UUID.randomUUID();
        when(manageSessions.list(userId, sid))
                .thenReturn(List.of(
                        new ManageSessions.MySession(sid, "Chrome on Windows", "203.0.113.9", AT, AT, true),
                        new ManageSessions.MySession(UUID.randomUUID(), "Unknown device", null, AT, AT, false)));

        mvc.perform(get("/api/v1/me/sessions").header("Authorization", auth(userId, sid)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(sid.toString()))
                .andExpect(jsonPath("$[0].device").value("Chrome on Windows"))
                .andExpect(jsonPath("$[0].current").value(true))
                .andExpect(jsonPath("$[1].ip").doesNotExist())
                .andExpect(jsonPath("$[1].current").value(false));
    }

    @Test
    void list_withoutToken_is401Unauthenticated() throws Exception {
        mvc.perform(get("/api/v1/me/sessions"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void revoke_anotherDevice_is204AndKeepsTheCookie() throws Exception {
        var userId = UUID.randomUUID();
        var target = UUID.randomUUID();

        var result = mvc.perform(delete("/api/v1/me/sessions/" + target)
                        .header("Authorization", auth(userId, UUID.randomUUID())))
                .andExpect(status().isNoContent())
                .andReturn();

        verify(manageSessions).revoke(eq(userId), eq(target), any());
        assertThat(result.getResponse().getHeader("Set-Cookie")).isNull();
    }

    @Test
    void revoke_theCurrentSession_is204AndClearsTheCookieLikeALogout() throws Exception {
        var userId = UUID.randomUUID();
        var sid = UUID.randomUUID();

        var result = mvc.perform(delete("/api/v1/me/sessions/" + sid).header("Authorization", auth(userId, sid)))
                .andExpect(status().isNoContent())
                .andReturn();

        verify(manageSessions).revoke(eq(userId), eq(sid), any());
        assertThat(result.getResponse().getHeader("Set-Cookie"))
                .startsWith("efz_refresh=;")
                .contains("Max-Age=0", "Path=/api/v1/auth");
    }

    @Test
    void revoke_unknownRevokedOrAnotherMembersSession_is404NotFound() throws Exception {
        var userId = UUID.randomUUID();
        var target = UUID.randomUUID();
        doThrow(new BusinessException(CommonErrorCode.NOT_FOUND, "Session not found."))
                .when(manageSessions)
                .revoke(eq(userId), eq(target), any());

        mvc.perform(delete("/api/v1/me/sessions/" + target).header("Authorization", auth(userId, UUID.randomUUID())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void revoke_idThatIsNotAUuid_is400() throws Exception {
        mvc.perform(delete("/api/v1/me/sessions/not-a-uuid")
                        .header("Authorization", auth(UUID.randomUUID(), UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").exists());
    }

    @Test
    void revoke_withoutToken_is401Unauthenticated() throws Exception {
        mvc.perform(delete("/api/v1/me/sessions/" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {}
}
