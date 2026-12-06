package com.edgefromzero.identity.signingkey.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.identity.signingkey.SigningKeyFixtures.InMemoryStore;
import com.edgefromzero.identity.signingkey.SigningKeyFixtures.MutableClock;
import com.edgefromzero.identity.signingkey.application.PemKeyFiles;
import com.edgefromzero.identity.signingkey.application.SigningKeySettings;
import com.edgefromzero.identity.signingkey.application.SigningKeys;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class JwksControllerTest {

    @TempDir
    Path dir;

    private final InMemoryStore store = new InMemoryStore();
    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-07T10:00:00Z"));
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        PemKeyFiles.generate(dir, "k1");
        PemKeyFiles.generate(dir, "k2");
        var ttl = Duration.ofMinutes(15);
        new SigningKeys(store, new SigningKeySettings(dir, "k1", false, ttl), clock).activateConfiguredKey();
        var keys = new SigningKeys(store, new SigningKeySettings(dir, "k2", false, ttl), clock);
        keys.activateConfiguredKey();
        mvc = MockMvcBuilders.standaloneSetup(new JwksController(keys)).build();
    }

    @Test
    void jwks_publishesActiveAndRetiringKeysWithPublicFieldsOnly() throws Exception {
        mvc.perform(get("/.well-known/jwks.json"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=300, public"))
                .andExpect(jsonPath("$.keys.length()").value(2))
                .andExpect(jsonPath("$.keys[?(@.kid=='k1')].kty").value("RSA"))
                .andExpect(jsonPath("$.keys[?(@.kid=='k2')].use").value("sig"))
                .andExpect(jsonPath("$.keys[?(@.kid=='k2')].alg").value("RS256"))
                .andExpect(jsonPath("$.keys[0].n").isNotEmpty())
                .andExpect(jsonPath("$.keys[0].e").value("AQAB"))
                .andExpect(jsonPath("$.keys[0].d").doesNotExist())
                .andExpect(jsonPath("$.keys[0].p").doesNotExist());
    }

    @Test
    void jwks_otherMethod_isNotAllowed() throws Exception {
        mvc.perform(post("/.well-known/jwks.json")).andExpect(status().isMethodNotAllowed());
    }
}
