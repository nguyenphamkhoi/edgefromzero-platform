package com.edgefromzero.identity.totp.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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
import com.edgefromzero.identity.session.application.SessionStarter;
import com.edgefromzero.identity.totp.application.LoginTotp;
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

/** Web layer only, no Docker: {@code POST /auth/login/totp} mapping, validation, cookie and error answers. */
@WebMvcTest(controllers = LoginTotpController.class)
@Import({
    SecurityConfig.class,
    WebSliceSecurityTestConfig.class,
    RateLimitFilter.class,
    GlobalExceptionHandler.class,
    ProblemResponseWriter.class,
    UniqueConstraintErrors.class,
    RequestIdFilter.class,
    LoginTotpController.class
})
class LoginTotpControllerTest {

    private static final String BODY = "{\"mfaTicket\":\"ticket-1\",\"code\":\"123456\"}";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private LoginTotp loginTotp;

    private org.springframework.test.web.servlet.ResultActions submit(String body) throws Exception {
        return mvc.perform(post("/api/v1/auth/login/totp")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    @Test
    void login_success_returnsTokensAndTheRefreshCookie() throws Exception {
        when(loginTotp.login(eq("ticket-1"), eq("123456"), any(), any()))
                .thenReturn(new SessionStarter.Started(UUID.randomUUID(), "access.jwt", 900, "RAW-REFRESH"));

        var result = submit(BODY)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.accessToken").value("access.jwt"))
                .andExpect(jsonPath("$.mfaRequired").value(false))
                .andReturn();

        assertThat(result.getResponse().getHeader("Set-Cookie"))
                .startsWith("efz_refresh=RAW-REFRESH;")
                .contains("HttpOnly", "Path=/api/v1/auth");
    }

    @Test
    void login_blankFields_areValidationFailed() throws Exception {
        submit("{\"mfaTicket\":\"\",\"code\":\" \"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(loginTotp);
    }

    @Test
    void login_badTicketAndBadCode_are401WithTheirCodes() throws Exception {
        when(loginTotp.login(any(), any(), any(), any()))
                .thenThrow(new BusinessException(IdentityErrorCode.MFA_TICKET_INVALID, "ticket"))
                .thenThrow(new BusinessException(IdentityErrorCode.LOGIN_MFA_CODE_INVALID, "code"));

        submit(BODY)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MFA_TICKET_INVALID"));
        var result = submit(BODY)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MFA_CODE_INVALID"))
                .andReturn();

        assertThat(result.getResponse().getHeader("Set-Cookie")).isNull();
    }

    @Test
    void login_overTheLimit_is429WithRetryAfter() throws Exception {
        when(loginTotp.login(any(), any(), any(), any())).thenThrow(new RateLimitedException(300));

        submit(BODY).andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After", "300"));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {}
}
