package com.edgefromzero.identity.session.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.app.SecurityConfig;
import com.edgefromzero.common.error.GlobalExceptionHandler;
import com.edgefromzero.common.error.ProblemResponseWriter;
import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.common.web.RateLimitFilter;
import com.edgefromzero.common.web.RequestIdFilter;
import com.edgefromzero.common.web.WebSliceSecurityTestConfig;
import com.edgefromzero.identity.session.application.RefreshSession;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Web layer only, no Docker: cookie in, cookie out, error answers of {@code POST /auth/refresh}. */
@WebMvcTest(controllers = RefreshController.class)
@Import({
    SecurityConfig.class,
    WebSliceSecurityTestConfig.class,
    RateLimitFilter.class,
    GlobalExceptionHandler.class,
    ProblemResponseWriter.class,
    UniqueConstraintErrors.class,
    RequestIdFilter.class,
    RefreshController.class
})
class RefreshControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private RefreshSession refresh;

    @Test
    void refresh_rotated_returnsTokenAndANewCookie() throws Exception {
        when(refresh.refresh(any())).thenReturn(new RefreshSession.Rotated("new.access.jwt", 900, "NEW-RAW"));

        var result = mvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie("efz_refresh", "OLD-RAW")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("new.access.jwt"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn();

        assertThat(result.getResponse().getHeader("Set-Cookie"))
                .startsWith("efz_refresh=NEW-RAW;")
                .contains("Path=/api/v1/auth", "Max-Age=2592000", "HttpOnly", "Secure", "SameSite=Lax");
        assertThat(result.getResponse().getContentAsString()).doesNotContain("NEW-RAW");
        var command = ArgumentCaptor.forClass(RefreshSession.Command.class);
        verify(refresh).refresh(command.capture());
        assertThat(command.getValue().refreshToken()).isEqualTo("OLD-RAW");
    }

    @Test
    void refresh_noCookie_isPassedAsNullAndRefusedWithoutSetCookie() throws Exception {
        when(refresh.refresh(any())).thenReturn(new RefreshSession.Invalid());

        var result = mvc.perform(post("/api/v1/auth/refresh"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_INVALID"))
                .andReturn();

        assertThat(result.getResponse().getHeader("Set-Cookie")).isNull();
        var command = ArgumentCaptor.forClass(RefreshSession.Command.class);
        verify(refresh).refresh(command.capture());
        assertThat(command.getValue().refreshToken()).isNull();
    }

    @Test
    void refresh_reused_is401TokenReusedAndClearsTheCookie() throws Exception {
        when(refresh.refresh(any())).thenReturn(new RefreshSession.Reused(UUID.randomUUID()));

        var result = mvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie("efz_refresh", "OLD-RAW")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TOKEN_REUSED"))
                .andReturn();

        assertThat(result.getResponse().getHeader("Set-Cookie"))
                .startsWith("efz_refresh=;")
                .contains("Max-Age=0", "Path=/api/v1/auth");
    }

    @Test
    void refresh_getMethod_isNotAllowed() throws Exception {
        mvc.perform(get("/api/v1/auth/refresh")).andExpect(status().isMethodNotAllowed());
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {}
}
