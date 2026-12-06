package com.edgefromzero.identity.signingkey;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.identity.signingkey.SigningKeyFixtures.InMemoryStore;
import com.edgefromzero.identity.signingkey.SigningKeyFixtures.MutableClock;
import com.edgefromzero.identity.signingkey.application.PemKeyFiles;
import com.edgefromzero.identity.signingkey.application.SigningKeyRetireJob;
import com.edgefromzero.identity.signingkey.application.SigningKeySettings;
import com.edgefromzero.identity.signingkey.application.SigningKeys;
import com.edgefromzero.identity.signingkey.domain.SigningKeyStatus;
import com.nimbusds.jose.jwk.JWK;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SigningKeysTest {

    private static final Duration TTL = Duration.ofMinutes(15);

    @TempDir
    Path dir;

    private final InMemoryStore store = new InMemoryStore();
    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-07T10:00:00Z"));

    private SigningKeys keys(String activeKid, boolean generateMissing) {
        return new SigningKeys(store, new SigningKeySettings(dir, activeKid, generateMissing, TTL), clock);
    }

    private List<String> publishedKids(SigningKeys keys) {
        return keys.publishedKeys().getKeys().stream()
                .map(JWK::getKeyID)
                .sorted()
                .toList();
    }

    @Test
    void activateConfiguredKey_fileExists_insertsItActiveAndPublishesIt() {
        PemKeyFiles.generate(dir, "k1");
        var keys = keys("k1", false);

        keys.activateConfiguredKey();

        assertThat(store.statusOf("k1")).isEqualTo(SigningKeyStatus.ACTIVE);
        assertThat(keys.activeKey().getKeyID()).isEqualTo("k1");
        assertThat(publishedKids(keys)).containsExactly("k1");
    }

    @Test
    void activateConfiguredKey_fileMissing_stopsTheStartWithAClearMessage() {
        var keys = keys("k1", false);

        assertThatThrownBy(keys::activateConfiguredKey)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("k1.pem")
                .hasMessageContaining("generate-signing-key k1");
        assertThat(store.all()).isEmpty();
    }

    @Test
    void activateConfiguredKey_fileMissingAndGenerationAllowed_generatesTheDevelopmentKey() {
        var keys = keys("dev-1", true);

        keys.activateConfiguredKey();

        assertThat(dir.resolve("dev-1.pem")).exists();
        assertThat(store.statusOf("dev-1")).isEqualTo(SigningKeyStatus.ACTIVE);
    }

    @Test
    void activateConfiguredKey_fileUnreadable_neverGeneratesOverIt() throws Exception {
        Files.writeString(dir.resolve("dev-1.pem"), "not a key");
        var keys = keys("dev-1", true);

        assertThatThrownBy(keys::activateConfiguredKey).isInstanceOf(IllegalStateException.class);
        assertThat(Files.readString(dir.resolve("dev-1.pem"))).isEqualTo("not a key");
    }

    @Test
    void activateConfiguredKey_newKid_rotatesThePreviousToRetiringUntilTheTokenTtlPasses() {
        PemKeyFiles.generate(dir, "k1");
        PemKeyFiles.generate(dir, "k2");
        keys("k1", false).activateConfiguredKey();

        var keys = keys("k2", false);
        keys.activateConfiguredKey();

        assertThat(store.statusOf("k1")).isEqualTo(SigningKeyStatus.RETIRING);
        assertThat(store.statusOf("k2")).isEqualTo(SigningKeyStatus.ACTIVE);
        assertThat(store.all().stream()
                        .filter(k -> k.kid().equals("k1"))
                        .findFirst()
                        .orElseThrow()
                        .retireAfter())
                .isEqualTo(clock.instant().plus(TTL));
        assertThat(publishedKids(keys)).containsExactly("k1", "k2");
    }

    @Test
    void activateConfiguredKey_sameKidTwice_changesNothing() {
        PemKeyFiles.generate(dir, "k1");
        var keys = keys("k1", false);
        keys.activateConfiguredKey();
        var first = store.all();

        clock.advance(Duration.ofHours(1));
        keys.activateConfiguredKey();

        assertThat(store.all()).isEqualTo(first);
    }

    @Test
    void activateConfiguredKey_backToARetiringKid_makesItActiveAgain() {
        PemKeyFiles.generate(dir, "k1");
        PemKeyFiles.generate(dir, "k2");
        keys("k1", false).activateConfiguredKey();
        keys("k2", false).activateConfiguredKey();

        keys("k1", false).activateConfiguredKey();

        assertThat(store.statusOf("k1")).isEqualTo(SigningKeyStatus.ACTIVE);
        assertThat(store.statusOf("k2")).isEqualTo(SigningKeyStatus.RETIRING);
    }

    @Test
    void retireExpired_afterTheRetireTime_retiresAndStopsPublishing() {
        PemKeyFiles.generate(dir, "k1");
        PemKeyFiles.generate(dir, "k2");
        keys("k1", false).activateConfiguredKey();
        var keys = keys("k2", false);
        keys.activateConfiguredKey();
        assertThat(keys.retireExpired()).isZero();

        clock.advance(TTL);
        var retired = keys.retireExpired();

        assertThat(retired).isEqualTo(1);
        assertThat(store.statusOf("k1")).isEqualTo(SigningKeyStatus.RETIRED);
        assertThat(publishedKids(keys)).containsExactly("k2");
    }

    @Test
    void retireJob_runsTheRetirement() {
        PemKeyFiles.generate(dir, "k1");
        PemKeyFiles.generate(dir, "k2");
        keys("k1", false).activateConfiguredKey();
        var keys = keys("k2", false);
        keys.activateConfiguredKey();
        clock.advance(TTL.plusSeconds(1));

        new SigningKeyRetireJob(keys).retire();

        assertThat(store.statusOf("k1")).isEqualTo(SigningKeyStatus.RETIRED);
        assertThat(store.statusOf("k2")).isEqualTo(SigningKeyStatus.ACTIVE);
    }

    @Test
    void activeKey_beforeActivation_isAnError() {
        assertThatThrownBy(() -> keys("k1", false).activeKey()).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void publishedKeys_neverContainPrivateMaterial() {
        PemKeyFiles.generate(dir, "k1");
        var keys = keys("k1", false);
        keys.activateConfiguredKey();

        var json = keys.publishedKeys().toJSONObject(true);

        assertThat(json.toString())
                .doesNotContain("\"d\"")
                .doesNotContain("\"p\"")
                .doesNotContain("\"q\"");
        assertThat(store.all().get(0).publicJwk()).doesNotContain("\"d\"");
    }
}
