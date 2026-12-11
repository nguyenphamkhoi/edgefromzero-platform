package com.edgefromzero.identity.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.testsupport.PostgresTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.util.UriComponentsBuilder;

/** IDN-08 with Google's client id set (skipped without Docker): the button appears and the start redirects to Google. */
@SpringBootTest(
        classes = com.edgefromzero.app.PlatformApplication.class,
        properties = {
            "management.server.port=",
            "platform.oauth.google.client-id=test-google-id",
            "platform.oauth.google.client-secret=test-google-value"
        })
@AutoConfigureMockMvc
class OAuthGoogleIT extends PostgresTestBase {

    @Autowired
    private MockMvc mvc;

    @Test
    void providers_googleConfigured_listsOnlyGoogle() throws Exception {
        mvc.perform(get("/api/v1/public/auth/providers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value("google"))
                .andExpect(jsonPath("$[0].name").value("Google"));
    }

    @Test
    void start_googleConfigured_redirectsToGoogleWithStatePkceAndNonce() throws Exception {
        var result = mvc.perform(get("/api/v1/auth/oauth/google/start"))
                .andExpect(status().isFound())
                .andReturn();

        var location = result.getResponse().getHeader("Location");
        assertThat(location).startsWith("https://accounts.google.com/o/oauth2/v2/auth?");
        var params = UriComponentsBuilder.fromUriString(location).build().getQueryParams();
        assertThat(params.getFirst("client_id")).isEqualTo("test-google-id");
        assertThat(params.getFirst("scope")).isEqualTo("openid%20email%20profile");
        assertThat(params.getFirst("redirect_uri")).endsWith("/api/v1/auth/oauth/google/callback");
        assertThat(params.getFirst("state")).isNotBlank();
        assertThat(params.getFirst("nonce")).isNotBlank();
        assertThat(params.getFirst("code_challenge_method")).isEqualTo("S256");
        assertThat(result.getResponse().getHeaders("Set-Cookie"))
                .anyMatch(c -> c.startsWith("efz_oauth=")
                        && c.contains("HttpOnly")
                        && c.contains("Path=/api/v1/auth/oauth")
                        && c.contains("Max-Age=600"));
    }

    @Test
    void start_githubNotConfigured_isNotFound() throws Exception {
        mvc.perform(get("/api/v1/auth/oauth/github/start")).andExpect(status().isNotFound());
    }
}
