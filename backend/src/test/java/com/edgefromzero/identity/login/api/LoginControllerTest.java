package com.edgefromzero.identity.login.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import com.edgefromzero.identity.login.application.Login;
import com.edgefromzero.identity.session.application.SessionStarter;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Web layer only, no Docker: mapping, validation, cookie attributes and error answers of {@code POST /auth/login}. */
@WebMvcTest(controllers = LoginController.class)
@Import({
    SecurityConfig.class,
    WebSliceSecurityTestConfig.class,
    RateLimitFilter.class,
    GlobalExceptionHandler.class,
    ProblemResponseWriter.class,
    UniqueConstraintErrors.class,
    RequestIdFilter.class,
    LoginController.class
})
class LoginControllerTest {

    private static final String BODY = "{\"email\":\"ann@example.com\",\"password\":\"correct horse battery\"}";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private Login login;

    private static Login.Authenticated authenticated() {
        return new Login.Authenticated(
                new SessionStarter.Started(UUID.randomUUID(), "access.jwt.value", 900, "RAW-REFRESH"));
    }

    @Test
    void login_success_returnsTokenBodyAndAnHttpOnlyRefreshCookie() throws Exception {
        when(login.login(any())).thenReturn(authenticated());

        var result = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("User-Agent", "Agent/1.0")
                        .content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("access.jwt.value"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.mfaRequired").value(false))
                .andExpect(jsonPath("$.mfaTicket").doesNotExist())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn();

        var cookie = result.getResponse().getHeader("Set-Cookie");
        assertThat(cookie)
                .startsWith("efz_refresh=RAW-REFRESH;")
                .contains("Path=/api/v1/auth")
                .contains("Max-Age=2592000")
                .contains("HttpOnly")
                .contains("Secure")
                .contains("SameSite=Lax");
        var command = ArgumentCaptor.forClass(Login.Command.class);
        verify(login).login(command.capture());
        assertThat(command.getValue().email()).isEqualTo("ann@example.com");
        assertThat(command.getValue().userAgent()).isEqualTo("Agent/1.0");
        assertThat(command.getValue().ip()).isNotBlank();
        assertThat(result.getResponse().getContentAsString()).doesNotContain("RAW-REFRESH");
    }

    @Test
    void login_secondFactorNeeded_returnsATicketWithoutACookie() throws Exception {
        when(login.login(any())).thenReturn(new Login.MfaRequired("ticket-123"));

        var result = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequired").value(true))
                .andExpect(jsonPath("$.mfaTicket").value("ticket-123"))
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.expiresIn").doesNotExist())
                .andReturn();

        assertThat(result.getResponse().getHeader("Set-Cookie")).isNull();
    }

    @Test
    void login_blankFieldsOrMissingBody_isValidationFailed() throws Exception {
        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\" \",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(login);
    }

    @Test
    void login_refused_is401InvalidCredentialsWithoutACookie() throws Exception {
        when(login.login(any()))
                .thenThrow(new BusinessException(IdentityErrorCode.INVALID_CREDENTIALS, "Email or password is wrong."));

        var result = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andReturn();

        assertThat(result.getResponse().getHeader("Set-Cookie")).isNull();
    }

    @Test
    void login_overTheAttemptLimit_is429WithRetryAfter() throws Exception {
        when(login.login(any())).thenThrow(new RateLimitedException(540));

        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andExpect(header().string("Retry-After", "540"));
    }

    @Test
    void login_otherMethod_isNotAllowed() throws Exception {
        mvc.perform(get("/api/v1/auth/login")).andExpect(status().isMethodNotAllowed());
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {}
}
