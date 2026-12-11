package com.edgefromzero.identity.session.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import org.junit.jupiter.api.Test;

class RefreshTokenSecretTest {

    @Test
    void generate_givesA256BitRawTokenAndItsSha256Hash() {
        var secret = RefreshTokenSecret.generate();

        assertThat(secret.raw()).hasSize(43).matches("[A-Za-z0-9_-]+");
        assertThat(secret.hash()).hasSize(64).matches("[0-9a-f]+").isEqualTo(RefreshTokenSecret.hash(secret.raw()));
    }

    @Test
    void hash_ofAKnownValue_isTheSha256Hex() {
        assertThat(RefreshTokenSecret.hash("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void generate_manyTimes_neverRepeats() {
        var seen = new HashSet<String>();
        for (var i = 0; i < 1000; i++) {
            assertThat(seen.add(RefreshTokenSecret.generate().raw())).isTrue();
        }
    }

    @Test
    void toString_hidesTheRawToken() {
        var secret = RefreshTokenSecret.generate();

        assertThat(secret.toString()).doesNotContain(secret.raw());
    }
}
