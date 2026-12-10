package com.edgefromzero.identity.session.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.app.SecurityConfig;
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
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Web layer only, no Docker: {@code POST /auth/logout} and {@code DELETE /me/sessions} with the real security chain. */
@WebMvcTest(controllers = {LogoutController.class, MySessionsController.class})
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
    LogoutController.class,
    MySessionsController.class
})
class LogoutControllerTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AccessTokenIssuer issuer;

    @MockitoBean
    private EndSession endSession;

    @MockitoBean
    private ManageSessions manageSessions;

    private String auth(UUID id) {
        return "Bearer " + new TestTokens(issuer).of(id, true, false, Role.MEMBER);
    }

    @Test
    void logout_withCookie_is204RevokesAndClearsTheCookie() throws Exception {
        var result = mvc.perform(post("/api/v1/auth/logout").cookie(new Cookie("efz_refresh", "RAW")))
                .andExpect(status().isNoContent())
                .andReturn();

        verify(endSession).logout("RAW");
        assertThat(result.getResponse().getHeader("Set-Cookie"))
                .startsWith("efz_refresh=;")
                .contains("Max-Age=0", "Path=/api/v1/auth", "HttpOnly", "Secure", "SameSite=Lax");
    }

    @Test
    void logout_withoutCookieAndWithoutToken_is204() throws Exception {
        mvc.perform(post("/api/v1/auth/logout")).andExpect(status().isNoContent());

        verify(endSession).logout(null);
    }

    @Test
    void logout_getMethod_isNotAllowed() throws Exception {
        mvc.perform(get("/api/v1/auth/logout")).andExpect(status().isMethodNotAllowed());
    }

    @Test
    void logoutEverywhere_authenticated_is204AndClearsTheCookie() throws Exception {
        var id = UUID.randomUUID();

        var result = mvc.perform(delete("/api/v1/me/sessions").header("Authorization", auth(id)))
                .andExpect(status().isNoContent())
                .andReturn();

        verify(endSession).logoutEverywhere(org.mockito.ArgumentMatchers.eq(id), org.mockito.ArgumentMatchers.any());
        assertThat(result.getResponse().getHeader("Set-Cookie"))
                .startsWith("efz_refresh=;")
                .contains("Max-Age=0");
    }

    @Test
    void logoutEverywhere_withoutToken_is401Unauthenticated() throws Exception {
        mvc.perform(delete("/api/v1/me/sessions"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {}
}
