package com.edgefromzero.identity.deletion.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.app.SecurityConfig;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.GlobalExceptionHandler;
import com.edgefromzero.common.error.ProblemResponseWriter;
import com.edgefromzero.common.error.RateLimitedException;
import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.common.web.RateLimitFilter;
import com.edgefromzero.common.web.RequestIdFilter;
import com.edgefromzero.common.web.WebSliceSecurityTestConfig;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.deletion.application.RequestDeletion;
import com.edgefromzero.identity.role.application.LastAdministratorException;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.identity.token.infrastructure.TokenConfig;
import com.edgefromzero.testsupport.TestKeys;
import com.edgefromzero.testsupport.TestTokens;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** IDN-13 web layer only, no Docker: {@code POST /api/v1/me/deletion} with the real security chain and real tokens. */
@WebMvcTest(controllers = DeletionController.class)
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
    DeletionController.class
})
class DeletionControllerTest {

    private static final Instant DUE = Instant.parse("2026-12-17T10:00:00Z");

    private final UUID user = UUID.randomUUID();
    private final UUID sid = UUID.randomUUID();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AccessTokenIssuer issuer;

    @MockitoBean
    private RequestDeletion deletion;

    private String auth() {
        return "Bearer " + new TestTokens(issuer).ofSession(user, sid, Role.MEMBER);
    }

    private org.springframework.test.web.servlet.ResultActions send(String body) throws Exception {
        return mvc.perform(post("/api/v1/me/deletion")
                .header("Authorization", auth())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    @Test
    void post_withPassword_is202WithTheDueDateAndClearsTheRefreshCookie() throws Exception {
        when(deletion.request(eq(user), eq(sid), eq("a-password"), any()))
                .thenReturn(new RequestDeletion.Scheduled(DUE));

        var result = send("{\"password\":\"a-password\"}")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.deletionDueAt").value("2026-12-17T10:00:00Z"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn();

        assertThat(result.getResponse().getHeader("Set-Cookie"))
                .startsWith("efz_refresh=;")
                .contains("Max-Age=0", "Path=/api/v1/auth");
    }

    @Test
    void post_emptyObjectAndNoBody_passAnUnsetPasswordForAnAccountWithoutOne() throws Exception {
        when(deletion.request(eq(user), eq(sid), eq(null), any())).thenReturn(new RequestDeletion.Scheduled(DUE));

        send("{}").andExpect(status().isAccepted());
        mvc.perform(post("/api/v1/me/deletion").header("Authorization", auth())).andExpect(status().isAccepted());

        verify(deletion, org.mockito.Mockito.times(2)).request(eq(user), eq(sid), eq(null), any());
    }

    @Test
    void post_passwordTooLong_is400ValidationFailedAndNothingRuns() throws Exception {
        send("{\"password\":\"" + "x".repeat(1025) + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(deletion);
    }

    @Test
    void post_wrongPassword_is400CurrentPasswordInvalid() throws Exception {
        when(deletion.request(any(), any(), any(), any()))
                .thenThrow(new BusinessException(
                        IdentityErrorCode.CURRENT_PASSWORD_INVALID, "The current password is wrong."));

        send("{\"password\":\"nope\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CURRENT_PASSWORD_INVALID"));
    }

    @Test
    void post_staleSessionOfAnAccountWithoutPassword_is403RecentLoginRequired() throws Exception {
        when(deletion.request(any(), any(), any(), any()))
                .thenThrow(new BusinessException(IdentityErrorCode.RECENT_LOGIN_REQUIRED, "Log in again."));

        send("{}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("RECENT_LOGIN_REQUIRED"));
    }

    @Test
    void post_lastAdministrator_is409() throws Exception {
        when(deletion.request(any(), any(), any(), any())).thenThrow(new LastAdministratorException());

        send("{\"password\":\"p\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_ADMINISTRATOR"));
    }

    @Test
    void post_tooManyWrongPasswords_is429WithRetryAfter() throws Exception {
        when(deletion.request(any(), any(), any(), any())).thenThrow(new RateLimitedException(120));

        send("{\"password\":\"p\"}")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "120"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    }

    @Test
    void post_withoutToken_is401Unauthenticated() throws Exception {
        mvc.perform(post("/api/v1/me/deletion")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        verifyNoInteractions(deletion);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {}
}
