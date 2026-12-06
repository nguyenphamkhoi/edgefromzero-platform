package com.edgefromzero.identity.token.infrastructure;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.app.SecurityConfig;
import com.edgefromzero.common.error.GlobalExceptionHandler;
import com.edgefromzero.common.error.ProblemResponseWriter;
import com.edgefromzero.common.error.UniqueConstraintErrors;
import com.edgefromzero.common.web.RequestIdFilter;
import com.edgefromzero.identity.signingkey.SigningKeyFixtures.InMemoryStore;
import com.edgefromzero.identity.signingkey.application.PemKeyFiles;
import com.edgefromzero.identity.signingkey.application.SigningKeySettings;
import com.edgefromzero.identity.signingkey.application.SigningKeys;
import com.edgefromzero.identity.token.application.AccessTokenClaims;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** An issued token authenticates through the real resource-server chain, and its permissions become authorities. */
@WebMvcTest(controllers = BearerAuthenticationTest.ProbeController.class)
@Import({
    SecurityConfig.class,
    TokenConfig.class,
    com.edgefromzero.common.web.WebSliceSecurityTestConfig.RateLimitBeans.class,
    com.edgefromzero.common.web.RateLimitFilter.class, // this test's own boot configuration scans no filter
    GlobalExceptionHandler.class,
    ProblemResponseWriter.class,
    UniqueConstraintErrors.class,
    RequestIdFilter.class,
    BearerAuthenticationTest.Keys.class,
    BearerAuthenticationTest.ProbeController.class
})
@TestPropertySource(properties = "platform.public-url=https://beta.example.test")
class BearerAuthenticationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AccessTokenIssuer issuer;

    private String token(String... permissions) {
        return issuer.issue(new AccessTokenClaims(
                UUID.randomUUID(), UUID.randomUUID(), List.of("MEMBER"), List.of(permissions), false));
    }

    @Test
    void request_withValidTokenHoldingThePermission_succeeds() throws Exception {
        mvc.perform(get("/api/v1/probe").header("Authorization", "Bearer " + token("POST_PUBLISH")))
                .andExpect(status().isOk());
    }

    @Test
    void request_withValidTokenWithoutThePermission_isForbidden() throws Exception {
        mvc.perform(get("/api/v1/probe").header("Authorization", "Bearer " + token("THREAD_CREATE")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void request_withoutToken_isUnauthenticated() throws Exception {
        mvc.perform(get("/api/v1/probe"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void request_withGarbageToken_isUnauthenticated() throws Exception {
        mvc.perform(get("/api/v1/probe").header("Authorization", "Bearer not-a-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {}

    @RestController
    static class ProbeController {

        @GetMapping("/api/v1/probe")
        @PreAuthorize("hasAuthority('POST_PUBLISH')")
        String probe() {
            return "ok";
        }
    }

    static class Keys {

        @Bean
        SigningKeys signingKeys(Clock clock) throws IOException {
            var dir = Files.createTempDirectory("test-keys");
            PemKeyFiles.generate(dir, "k1");
            var keys = new SigningKeys(
                    new InMemoryStore(), new SigningKeySettings(dir, "k1", false, Duration.ofMinutes(15)), clock);
            keys.activateConfiguredKey();
            return keys;
        }
    }
}
