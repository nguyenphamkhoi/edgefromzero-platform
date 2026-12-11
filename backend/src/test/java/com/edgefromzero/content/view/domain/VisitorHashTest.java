package com.edgefromzero.content.view.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class VisitorHashTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 12);
    private static final String IP = "198.51.100.7";
    private static final String AGENT = "Mozilla/5.0 (X11; Linux x86_64) Firefox/133.0";

    private static byte[] salt(int fill) {
        var salt = new byte[VisitorHash.SALT_BYTES];
        Arrays.fill(salt, (byte) fill);
        return salt;
    }

    @Test
    void of_sameInputs_sameSixtyFourHexCharacters() {
        var first = VisitorHash.of(salt(1), DAY, IP, AGENT);

        assertThat(first).isEqualTo(VisitorHash.of(salt(1), DAY, IP, AGENT)).matches("[0-9a-f]{64}");
    }

    @Test
    void of_anotherDaySaltIpOrAgent_differs() {
        var base = VisitorHash.of(salt(1), DAY, IP, AGENT);

        assertThat(VisitorHash.of(salt(1), DAY.plusDays(1), IP, AGENT)).isNotEqualTo(base);
        assertThat(VisitorHash.of(salt(2), DAY, IP, AGENT)).isNotEqualTo(base);
        assertThat(VisitorHash.of(salt(1), DAY, "198.51.100.8", AGENT)).isNotEqualTo(base);
        assertThat(VisitorHash.of(salt(1), DAY, IP, AGENT + " ")).isNotEqualTo(base);
    }

    @Test
    void of_charactersMovedBetweenParts_differs() {
        assertThat(VisitorHash.of(salt(1), DAY, "10.0.0.1", "1Agent"))
                .isNotEqualTo(VisitorHash.of(salt(1), DAY, "10.0.0.11", "Agent"));
    }

    @Test
    void of_nullAgent_isTheEmptyAgent() {
        assertThat(VisitorHash.of(salt(1), DAY, IP, null)).isEqualTo(VisitorHash.of(salt(1), DAY, IP, ""));
    }

    @Test
    void of_saltOfAnotherLength_isRefused() {
        assertThatThrownBy(() -> VisitorHash.of(new byte[16], DAY, IP, AGENT))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
