package com.edgefromzero.identity.sanction.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class SanctionTermsTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");

    @Test
    void reason_threeCharacters_isKeptTrimmed() {
        assertThat(SanctionTerms.reason("  abc  ")).isEqualTo("abc");
    }

    @Test
    void reason_fiveHundredCharacters_isAccepted() {
        assertThat(SanctionTerms.reason("x".repeat(500))).hasSize(500);
    }

    @Test
    void reason_tooShortTooLongNullOrBlank_isRejected() {
        assertThatThrownBy(() -> SanctionTerms.reason("ab")).isInstanceOf(SanctionRejectedException.class);
        assertThatThrownBy(() -> SanctionTerms.reason("x".repeat(501))).isInstanceOf(SanctionRejectedException.class);
        assertThatThrownBy(() -> SanctionTerms.reason("   ")).isInstanceOf(SanctionRejectedException.class);
        assertThatThrownBy(() -> SanctionTerms.reason(null)).isInstanceOf(SanctionRejectedException.class);
    }

    @Test
    void reason_controlCharacter_isRejected() {
        assertThatThrownBy(() -> SanctionTerms.reason("bad\u0000reason")).isInstanceOf(SanctionRejectedException.class);
    }

    @Test
    void until_permanentBan_isAllowed() {
        assertThat(SanctionTerms.until(SanctionKind.BAN, null, NOW)).isNull();
    }

    @Test
    void until_muteWithoutEnd_isRejected() {
        assertThatThrownBy(() -> SanctionTerms.until(SanctionKind.MUTE, null, NOW))
                .isInstanceOf(SanctionRejectedException.class);
    }

    @Test
    void until_notInTheFuture_isRejected() {
        assertThatThrownBy(() -> SanctionTerms.until(SanctionKind.BAN, NOW, NOW))
                .isInstanceOf(SanctionRejectedException.class);
        assertThatThrownBy(() -> SanctionTerms.until(SanctionKind.MUTE, NOW.minusSeconds(1), NOW))
                .isInstanceOf(SanctionRejectedException.class);
    }

    @Test
    void until_muteBeyondOneYear_isRejectedButExactlyOneYearIsAllowed() {
        var oneYear = Instant.parse("2027-12-10T10:00:00Z");

        assertThat(SanctionTerms.until(SanctionKind.MUTE, oneYear, NOW)).isEqualTo(oneYear);
        assertThatThrownBy(() -> SanctionTerms.until(SanctionKind.MUTE, oneYear.plusSeconds(1), NOW))
                .isInstanceOf(SanctionRejectedException.class);
    }

    @Test
    void until_banBeyondOneYear_isAllowed() {
        var later = Instant.parse("2035-01-01T00:00:00Z");

        assertThat(SanctionTerms.until(SanctionKind.BAN, later, NOW)).isEqualTo(later);
    }

    @Test
    void isActive_followsLiftAndEnd() {
        assertThat(SanctionTerms.isActive(null, null, NOW)).isTrue();
        assertThat(SanctionTerms.isActive(NOW.plusSeconds(1), null, NOW)).isTrue();
        assertThat(SanctionTerms.isActive(NOW, null, NOW)).isFalse();
        assertThat(SanctionTerms.isActive(null, NOW, NOW)).isFalse();
    }
}
