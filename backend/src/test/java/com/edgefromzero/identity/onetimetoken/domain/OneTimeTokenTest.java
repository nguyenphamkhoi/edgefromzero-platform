package com.edgefromzero.identity.onetimetoken.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OneTimeTokenTest {

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");

    @Test
    void issue_storesOnlyTheSha256HashOfTheRawToken() {
        var issued = OneTimeToken.issue(TokenPurpose.VERIFY_EMAIL, UUID.randomUUID(), null, NOW, Duration.ofHours(24));

        assertThat(issued.token().tokenHash()).hasSize(64).isEqualTo(OneTimeToken.hash(issued.raw()));
        assertThat(issued.token().tokenHash()).doesNotContain(issued.raw());
        assertThat(issued.raw()).hasSizeGreaterThanOrEqualTo(40);
        assertThat(issued.toString()).doesNotContain(issued.raw());
    }

    @Test
    void hash_ofKnownInput_isLowerCaseHexSha256() {
        assertThat(OneTimeToken.hash("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void issue_twice_givesDifferentTokens() {
        var one = OneTimeToken.issue(TokenPurpose.VERIFY_EMAIL, UUID.randomUUID(), null, NOW, Duration.ofHours(24));
        var two = OneTimeToken.issue(TokenPurpose.VERIFY_EMAIL, UUID.randomUUID(), null, NOW, Duration.ofHours(24));

        assertThat(one.raw()).isNotEqualTo(two.raw());
    }

    @Test
    void isUsableAt_before24Hours_isTrueAndAfterIsFalse() {
        var token = OneTimeToken.issue(TokenPurpose.VERIFY_EMAIL, UUID.randomUUID(), null, NOW, Duration.ofHours(24))
                .token();

        assertThat(token.expiresAt()).isEqualTo(NOW.plus(Duration.ofHours(24)));
        assertThat(token.isUsableAt(NOW.plus(Duration.ofHours(23)))).isTrue();
        assertThat(token.isUsableAt(NOW.plus(Duration.ofHours(24)))).isFalse();
    }
}
