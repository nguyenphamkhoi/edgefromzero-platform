package com.edgefromzero.identity.signingkey;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.identity.signingkey.application.SigningKeySettings;
import com.edgefromzero.identity.signingkey.application.SigningKeyStore;
import com.edgefromzero.identity.signingkey.application.SigningKeys;
import com.edgefromzero.identity.token.application.AccessTokenClaims;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;

/** The signing keys against PostgreSQL: the real start (key generated into target/test-keys), table, JWKS and a token. */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class SigningKeysIT extends PostgresTestBase {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private SigningKeys keys;

    @Autowired
    private SigningKeySettings settings;

    @Autowired
    private SigningKeyStore store;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private JwtDecoder decoder;

    private String statusOf(String kid) {
        return jdbc.queryForObject("SELECT status FROM identity.signing_keys WHERE kid = ?", String.class, kid);
    }

    @Test
    void start_activatesTheConfiguredKeyInTheDatabase() {
        assertThat(statusOf(settings.activeKid())).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject(
                        "SELECT private_key_file FROM identity.signing_keys WHERE kid = ?",
                        String.class,
                        settings.activeKid()))
                .isEqualTo(settings.activeKid() + ".pem");
    }

    @Test
    void secondActiveRow_isRejectedByThePartialUniqueIndex() {
        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO identity.signing_keys (kid, status, public_jwk, private_key_file, activated_at)"
                                + " VALUES ('rogue', 'ACTIVE', '{}', 'rogue.pem', now())"))
                .isInstanceOf(DuplicateKeyException.class)
                .hasMessageContaining("signing_keys_one_active_uq");
    }

    @Test
    void jwks_isPublicAndListsTheActiveKey() throws Exception {
        mvc.perform(get("/.well-known/jwks.json"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=300, public"))
                .andExpect(jsonPath("$.keys[?(@.kid=='" + settings.activeKid() + "')].alg")
                        .value("RS256"));
    }

    @Test
    void issuedToken_isAcceptedByTheDecoder() {
        var token =
                issuer.issue(new AccessTokenClaims(UUID.randomUUID(), UUID.randomUUID(), List.of(), List.of(), false));

        assertThat(decoder.decode(token).getHeaders()).containsEntry("kid", settings.activeKid());
    }

    @Test
    void retireExpired_rotatedKeyPastItsTime_becomesRetiredInTheDatabase() {
        jdbc.update(
                "INSERT INTO identity.signing_keys (kid, status, public_jwk, private_key_file, activated_at, retire_after)"
                        + " VALUES ('old-it', 'RETIRING', '{}', 'old-it.pem', now(), ?)",
                java.sql.Timestamp.from(Instant.now().minus(Duration.ofMinutes(1))));

        var retired = keys.retireExpired();

        assertThat(retired).isGreaterThanOrEqualTo(1);
        assertThat(statusOf("old-it")).isEqualTo("RETIRED");
        assertThat(statusOf(settings.activeKid())).isEqualTo("ACTIVE");
    }

    @Test
    void activateConfiguredKey_newKid_rotatesTheActiveRowInTheDatabase() {
        var previous = settings.activeKid();
        var next = "it-" + UUID.randomUUID().toString().substring(0, 8);
        try {
            var rotated = new SigningKeys(
                    store,
                    new SigningKeySettings(settings.dir(), next, true, settings.accessTokenTtl()),
                    java.time.Clock.systemUTC());
            rotated.activateConfiguredKey();

            assertThat(statusOf(next)).isEqualTo("ACTIVE");
            assertThat(statusOf(previous)).isEqualTo("RETIRING");
            assertThat(jdbc.queryForObject(
                            "SELECT retire_after IS NOT NULL FROM identity.signing_keys WHERE kid = ?",
                            Boolean.class,
                            previous))
                    .isTrue();
        } finally {
            keys.activateConfiguredKey(); // back to the configured key for the other tests
        }
    }
}
