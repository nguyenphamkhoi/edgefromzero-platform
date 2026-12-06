package com.edgefromzero.identity.token.infrastructure;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.app.SecurityConfig;
import com.edgefromzero.common.error.GlobalExceptionHandler;
import com.edgefromzero.common.error.ProblemResponseWriter;
import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.common.web.RequestIdFilter;
import com.edgefromzero.common.web.WebSliceSecurityTestConfig;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.TestKeys;
import com.edgefromzero.testsupport.TestTokens;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** ADR 0008 point 4 through the real chain: a staff token with {@code mfa: false} reaches only /me, /auth, /public. */
@WebMvcTest(controllers = MfaRequiredFilterTest.ProbeController.class)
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
    MfaRequiredFilterTest.ProbeController.class
})
@TestPropertySource(properties = "platform.public-url=https://beta.example.test")
class MfaRequiredFilterTest {

    private static final List<String> NO_PERMS = List.of();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AccessTokenIssuer issuer;

    private String token(List<String> roles, boolean mfa) {
        return "Bearer " + new TestTokens(issuer).custom(UUID.randomUUID(), roles, NO_PERMS, mfa);
    }

    @Test
    void request_staffTokenWithoutMfaOutsideTheOpenPaths_isMfaRequired() throws Exception {
        for (var role : List.of("ADMIN", "MODERATOR", "AUTHOR")) {
            mvc.perform(get("/api/v1/admin/probe").header("Authorization", token(List.of("MEMBER", role), false)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
        }
    }

    @Test
    void request_staffTokenWithoutMfaToMeEndpoints_passes() throws Exception {
        mvc.perform(get("/api/v1/me/probe").header("Authorization", token(List.of("MEMBER", "ADMIN"), false)))
                .andExpect(status().isOk());
    }

    @Test
    void request_staffTokenWithoutMfaToAuthAndPublic_passes() throws Exception {
        mvc.perform(get("/api/v1/auth/probe").header("Authorization", token(List.of("ADMIN"), false)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/public/probe").header("Authorization", token(List.of("ADMIN"), false)))
                .andExpect(status().isOk());
    }

    @Test
    void request_staffTokenWithMfa_passes() throws Exception {
        mvc.perform(get("/api/v1/admin/probe").header("Authorization", token(List.of("MEMBER", "ADMIN"), true)))
                .andExpect(status().isOk());
    }

    @Test
    void request_memberTokenWithoutMfa_passes() throws Exception {
        mvc.perform(get("/api/v1/admin/probe").header("Authorization", token(List.of("MEMBER"), false)))
                .andExpect(status().isOk());
    }

    @Test
    void request_withoutToken_isNotAMfaMatter() throws Exception {
        mvc.perform(get("/api/v1/admin/probe"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {}

    @RestController
    static class ProbeController {

        @GetMapping({"/api/v1/admin/probe", "/api/v1/me/probe", "/api/v1/auth/probe", "/api/v1/public/probe"})
        String probe() {
            return "ok";
        }
    }
}
