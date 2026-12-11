package com.edgefromzero.identity.totp.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** RFC 6238 appendix B (SHA-1 secret "12345678901234567890"; the 6-digit code is the last 6 digits of the 8-digit one). */
class TotpTest {

    private static final byte[] RFC_SECRET = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    @Test
    void code_rfc6238Sha1Vectors_matchTheSpecification() {
        assertCode(59L, "287082");
        assertCode(1111111109L, "081804");
        assertCode(1111111111L, "050471");
        assertCode(1234567890L, "005924");
        assertCode(2000000000L, "279037");
        assertCode(20000000000L, "353130");
    }

    private static void assertCode(long epochSecond, String expected) {
        assertThat(Totp.code(RFC_SECRET, Totp.stepAt(Instant.ofEpochSecond(epochSecond))))
                .isEqualTo(expected);
    }

    @Test
    void matchingStep_codeOfAdjacentStep_isAcceptedWithThatStep() {
        var now = Instant.ofEpochSecond(1111111111L);
        var step = Totp.stepAt(now);

        assertThat(Totp.matchingStep(RFC_SECRET, Totp.code(RFC_SECRET, step), now))
                .hasValue(step);
        assertThat(Totp.matchingStep(RFC_SECRET, Totp.code(RFC_SECRET, step - 1), now))
                .hasValue(step - 1);
        assertThat(Totp.matchingStep(RFC_SECRET, Totp.code(RFC_SECRET, step + 1), now))
                .hasValue(step + 1);
    }

    @Test
    void matchingStep_codeTwoStepsAway_isRefused() {
        var now = Instant.ofEpochSecond(1111111111L);
        var step = Totp.stepAt(now);

        assertThat(Totp.matchingStep(RFC_SECRET, Totp.code(RFC_SECRET, step - 2), now))
                .isEmpty();
        assertThat(Totp.matchingStep(RFC_SECRET, Totp.code(RFC_SECRET, step + 2), now))
                .isEmpty();
    }

    @Test
    void matchingStep_notSixDigits_isRefused() {
        var now = Instant.ofEpochSecond(59L);

        assertThat(Totp.matchingStep(RFC_SECRET, "28708", now)).isEmpty();
        assertThat(Totp.matchingStep(RFC_SECRET, "2870821", now)).isEmpty();
        assertThat(Totp.matchingStep(RFC_SECRET, "28708a", now)).isEmpty();
        assertThat(Totp.matchingStep(RFC_SECRET, null, now)).isEmpty();
    }

    @Test
    void newSecret_is160RandomBits() {
        var first = Totp.newSecret();

        assertThat(first).hasSize(20);
        assertThat(Totp.newSecret()).isNotEqualTo(first);
    }

    @Test
    void base32_roundTripsAndMatchesTheRfc4648Vectors() {
        assertThat(Base32.encode("foobar".getBytes(StandardCharsets.US_ASCII))).isEqualTo("MZXW6YTBOI");
        assertThat(Base32.decode("mzxw 6ytb-oi")).isEqualTo("foobar".getBytes(StandardCharsets.US_ASCII));
        var secret = Totp.newSecret();
        assertThat(Base32.decode(Base32.encode(secret))).isEqualTo(secret);
        assertThat(Base32.encode(secret)).hasSize(32);
    }

    @Test
    void otpauthUrl_hasTheParametersOfAnAuthenticatorLink() {
        assertThat(Totp.otpauthUrl("EdgeFromZero", "ann", "ABCDEFGH"))
                .isEqualTo("otpauth://totp/EdgeFromZero:ann?secret=ABCDEFGH&issuer=EdgeFromZero"
                        + "&algorithm=SHA1&digits=6&period=30");
    }

    @Test
    void recoveryCodes_areTenDistinctCodesInTheDocumentedShape() {
        var codes = RecoveryCodes.generate();

        assertThat(codes).hasSize(10).doesNotHaveDuplicates().allMatch(c -> c.matches("[A-Z2-7]{5}-[A-Z2-7]{5}"));
    }

    @Test
    void recoveryCodes_normalise_acceptsLowerCaseAndSpacesButNotOtherShapes() {
        assertThat(RecoveryCodes.normalise(" abcde-fg234 ")).isEqualTo("ABCDE-FG234");
        assertThat(RecoveryCodes.normalise("abcdefg234")).isNull();
        assertThat(RecoveryCodes.normalise("123456")).isNull();
        assertThat(RecoveryCodes.normalise(null)).isNull();
    }
}
