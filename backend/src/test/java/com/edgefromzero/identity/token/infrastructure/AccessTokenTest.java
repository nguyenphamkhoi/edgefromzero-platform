package com.edgefromzero.identity.token.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.identity.signingkey.SigningKeyFixtures.InMemoryStore;
import com.edgefromzero.identity.signingkey.SigningKeyFixtures.MutableClock;
import com.edgefromzero.identity.signingkey.application.PemKeyFiles;
import com.edgefromzero.identity.signingkey.application.SigningKeySettings;
import com.edgefromzero.identity.signingkey.application.SigningKeys;
import com.edgefromzero.identity.token.application.AccessTokenClaims;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;

class AccessTokenTest {

    private static final Duration TTL = Duration.ofMinutes(15);
    private static final String ISSUER = "https://beta.example.test";

    @TempDir
    Path dir;

    private final InMemoryStore store = new InMemoryStore();
    private final MutableClock clock =
            new MutableClock(Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
    private final TokenConfig config = new TokenConfig();
    private final AccessTokenClaims claims = new AccessTokenClaims(
            UUID.randomUUID(), UUID.randomUUID(), List.of("MEMBER"), List.of("POST_PUBLISH", "THREAD_CREATE"), true);

    private SigningKeys keys;
    private AccessTokenIssuer issuer;
    private JwtDecoder decoder;

    @BeforeEach
    void setUp() {
        PemKeyFiles.generate(dir, "k1");
        activate("k1");
    }

    private void activate(String kid) {
        keys = new SigningKeys(store, new SigningKeySettings(dir, kid, false, TTL), clock);
        keys.activateConfiguredKey();
        issuer = config.accessTokenIssuer(config.jwtEncoder(keys), keys, clock, ISSUER, TTL);
        decoder = config.jwtDecoder(keys, ISSUER);
    }

    @Test
    void issue_thenDecode_roundTripsEveryClaim() {
        var token = issuer.issue(claims);

        var jwt = decoder.decode(token);

        assertThat(jwt.getHeaders()).containsEntry("kid", "k1").containsEntry("alg", "RS256");
        assertThat(jwt.getSubject()).isEqualTo(claims.userId().toString());
        assertThat(jwt.getClaimAsString("sid")).isEqualTo(claims.sessionId().toString());
        assertThat(jwt.getClaimAsStringList("roles")).containsExactly("MEMBER");
        assertThat(jwt.getClaimAsStringList("perms")).containsExactly("POST_PUBLISH", "THREAD_CREATE");
        assertThat(jwt.getClaimAsBoolean("mfa")).isTrue();
        assertThat(jwt.getIssuer()).hasToString(ISSUER);
        assertThat(jwt.getAudience()).containsExactly("platform");
        assertThat(jwt.getIssuedAt()).isEqualTo(clock.instant());
        assertThat(jwt.getExpiresAt()).isEqualTo(clock.instant().plus(TTL));
        assertThat(jwt.getId()).isNotBlank();
    }

    @Test
    void issue_withHandleAndDisplayName_putsThemInTheTokenAndWithoutThemOmitsTheClaims() {
        var withNames = new AccessTokenClaims(
                claims.userId(), claims.sessionId(), List.of("MEMBER"), List.of(), false, "ann", "Ann");

        var named = decoder.decode(issuer.issue(withNames));
        var plain = decoder.decode(issuer.issue(claims));

        assertThat(named.getClaimAsString("handle")).isEqualTo("ann");
        assertThat(named.getClaimAsString("displayName")).isEqualTo("Ann");
        assertThat(plain.getClaims()).doesNotContainKeys("handle", "displayName");
    }

    @Test
    void issue_twice_givesDistinctTokenIds() {
        var first = decoder.decode(issuer.issue(claims)).getId();
        var second = decoder.decode(issuer.issue(claims)).getId();

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void decode_expiredToken_isRefused() {
        var expired = tokenAt(Instant.now().minus(TTL).minusSeconds(60), "k1");

        assertThatThrownBy(() -> decoder.decode(expired)).isInstanceOf(JwtException.class);
    }

    @Test
    void decode_expiredWithinThirtySecondSkew_isAccepted() {
        var token = tokenAt(Instant.now().minus(TTL).minusSeconds(10), "k1");

        assertThat(decoder.decode(token)).isNotNull();
    }

    @Test
    void decode_tokenOfAnUnknownKid_isRefused() {
        PemKeyFiles.generate(dir, "stranger");
        var strangerKeys =
                new SigningKeys(new InMemoryStore(), new SigningKeySettings(dir, "stranger", false, TTL), clock);
        strangerKeys.activateConfiguredKey();
        var foreign = config.accessTokenIssuer(config.jwtEncoder(strangerKeys), strangerKeys, clock, ISSUER, TTL)
                .issue(claims);

        assertThatThrownBy(() -> decoder.decode(foreign)).isInstanceOf(JwtException.class);
    }

    @Test
    void decode_afterRotation_acceptsTokensOfTheRetiringAndTheActiveKey() {
        var oldToken = issuer.issue(claims);
        PemKeyFiles.generate(dir, "k2");

        activate("k2");
        var newToken = issuer.issue(claims);

        assertThat(decoder.decode(oldToken).getHeaders()).containsEntry("kid", "k1");
        assertThat(decoder.decode(newToken).getHeaders()).containsEntry("kid", "k2");
    }

    @Test
    void decode_tokenOfARetiredKey_isRefused() {
        var oldToken = issuer.issue(claims);
        PemKeyFiles.generate(dir, "k2");
        activate("k2");

        clock.advance(TTL);
        keys.retireExpired();

        assertThatThrownBy(() -> decoder.decode(oldToken)).isInstanceOf(JwtException.class);
        assertThat(decoder.decode(issuer.issue(claims))).isNotNull();
    }

    @Test
    void decode_wrongIssuer_isRefused() {
        var other = config.accessTokenIssuer(config.jwtEncoder(keys), keys, clock, "https://elsewhere.test", TTL);

        assertThatThrownBy(() -> decoder.decode(other.issue(claims))).isInstanceOf(JwtException.class);
    }

    @Test
    void decode_wrongAudience_isRefused() {
        var token = encode(JwtClaimsSet.builder()
                .subject("x")
                .issuer(ISSUER)
                .audience(List.of("somebody-else"))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plus(TTL))
                .build());

        assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void decode_tamperedPayload_isRefused() {
        var parts = issuer.issue(claims).split("\\.");
        var forged = parts[0] + "."
                + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString("{\"sub\":\"admin\"}".getBytes())
                + "." + parts[2];

        assertThatThrownBy(() -> decoder.decode(forged)).isInstanceOf(JwtException.class);
    }

    @Test
    void decode_garbage_isRefused() {
        assertThatThrownBy(() -> decoder.decode("not-a-jwt")).isInstanceOf(JwtException.class);
    }

    private String tokenAt(Instant issuedAt, String kid) {
        return encode(
                JwtClaimsSet.builder()
                        .subject("x")
                        .issuer(ISSUER)
                        .audience(List.of("platform"))
                        .issuedAt(issuedAt)
                        .expiresAt(issuedAt.plus(TTL))
                        .build(),
                kid);
    }

    private String encode(JwtClaimsSet claimsSet) {
        return encode(claimsSet, "k1");
    }

    private String encode(JwtClaimsSet claimsSet, String kid) {
        var header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(kid).build();
        return config.jwtEncoder(keys)
                .encode(JwtEncoderParameters.from(header, claimsSet))
                .getTokenValue();
    }
}
