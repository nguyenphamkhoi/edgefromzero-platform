package com.edgefromzero.identity.oauth.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class FakeProviderTest {

    private static final String VERIFIER = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
    private static final String CHALLENGE = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";
    private static final String CALLBACK = "http://localhost:5183/api/v1/auth/oauth/fake/callback";

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-10T10:00:00Z"));
    private final FakeProvider provider = new FakeProvider(clock, new MockEnvironment());

    /** A clock the test can move. */
    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private String code(String challenge) {
        return provider.issueCode(provider.identity("alice").orElseThrow(), challenge, CALLBACK);
    }

    @Test
    void challengeOf_rfc7636Example_matches() {
        assertThat(FakeProvider.challengeOf(VERIFIER)).isEqualTo(CHALLENGE);
    }

    @Test
    void redeem_rightVerifier_givesTokenForTheIdentityOnce() {
        var code = code(CHALLENGE);

        var token = provider.redeem(code, VERIFIER, CALLBACK);

        assertThat(token).isPresent();
        assertThat(provider.identityOfToken(token.get()).orElseThrow().email()).isEqualTo("alice@fake.test");
        assertThat(provider.redeem(code, VERIFIER, CALLBACK)).isEmpty();
    }

    @Test
    void redeem_wrongVerifierOrRedirectOrExpired_isRefused() {
        assertThat(provider.redeem(code(CHALLENGE), "another-verifier", CALLBACK))
                .isEmpty();
        assertThat(provider.redeem(code(CHALLENGE), VERIFIER, "http://evil.example/cb"))
                .isEmpty();
        var late = code(CHALLENGE);
        clock.advance(Duration.ofMinutes(3));
        assertThat(provider.redeem(late, VERIFIER, CALLBACK)).isEmpty();
        assertThat(provider.redeem(null, VERIFIER, CALLBACK)).isEmpty();
    }

    @Test
    void identityOfToken_expiredOrUnknown_isEmpty() {
        var token = provider.redeem(code(null), null, CALLBACK).orElseThrow();
        clock.advance(Duration.ofMinutes(6));

        assertThat(provider.identityOfToken(token)).isEmpty();
        assertThat(provider.identityOfToken("nope")).isEmpty();
        assertThat(provider.identityOfToken(null)).isEmpty();
    }

    @Test
    void identities_areTwoVerifiedAndOneUnverified() {
        assertThat(FakeProvider.IDENTITIES)
                .extracting(FakeProvider.Identity::email, FakeProvider.Identity::emailVerified)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("alice@fake.test", true),
                        org.assertj.core.groups.Tuple.tuple("bob@fake.test", true),
                        org.assertj.core.groups.Tuple.tuple("eve@fake.test", false));
    }
}
