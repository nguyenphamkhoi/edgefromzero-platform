package com.edgefromzero.identity.oauth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.testsupport.PostgresTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/** IDN-08 with no provider configured (skipped without Docker): no buttons, and every OAuth path answers 404. */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class OAuthDisabledIT extends PostgresTestBase {

    @Autowired
    private MockMvc mvc;

    @Test
    void providers_nothingConfigured_isEmptyList() throws Exception {
        mvc.perform(get("/api/v1/public/auth/providers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void start_nothingConfigured_isNotFoundForEveryProvider() throws Exception {
        for (var provider : new String[] {"google", "github", "fake"}) {
            mvc.perform(get("/api/v1/auth/oauth/" + provider + "/start"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        }
    }

    @Test
    void fakeEndpoints_fakeProviderOff_areNotFound() throws Exception {
        mvc.perform(get("/api/v1/auth/oauth/fake/authorize")).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/auth/oauth/fake/token")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/auth/oauth/fake/userinfo")).andExpect(status().isNotFound());
    }

    @Test
    void callback_nothingConfigured_failsWithTheSameAnswerAsAnyOtherFailure() throws Exception {
        mvc.perform(get("/api/v1/auth/oauth/google/callback").param("code", "x").param("state", "y"))
                .andExpect(status().isFound())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Location", "http://localhost:5183/auth/complete?error=OAUTH_FAILED"));
    }
}
