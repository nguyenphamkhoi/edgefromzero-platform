package com.edgefromzero.identity.token.application;

import com.edgefromzero.common.id.Ids;
import com.edgefromzero.identity.signingkey.application.SigningKeys;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

/** Signs access tokens (ADR 0005): RS256, header {@code kid} of the active key, 15 minutes by default. */
public class AccessTokenIssuer {

    public static final String AUDIENCE = "platform";

    private final JwtEncoder encoder;
    private final SigningKeys keys;
    private final Clock clock;
    private final String issuer;
    private final Duration ttl;

    public AccessTokenIssuer(JwtEncoder encoder, SigningKeys keys, Clock clock, String issuer, Duration ttl) {
        this.encoder = encoder;
        this.keys = keys;
        this.clock = clock;
        this.issuer = issuer;
        this.ttl = ttl;
    }

    public String issue(AccessTokenClaims claims) {
        var now = clock.instant();
        var header = JwsHeader.with(SignatureAlgorithm.RS256)
                .keyId(keys.activeKey().getKeyID())
                .build();
        var set = JwtClaimsSet.builder()
                .subject(claims.userId().toString())
                .issuer(issuer)
                .audience(List.of(AUDIENCE))
                .issuedAt(now)
                .expiresAt(now.plus(ttl))
                .id(Ids.newId().toString())
                .claim("sid", claims.sessionId().toString())
                .claim("roles", claims.roles())
                .claim("perms", claims.permissions())
                .claim("mfa", claims.mfa());
        if (claims.handle() != null) {
            set.claim("handle", claims.handle());
        }
        if (claims.displayName() != null) {
            set.claim("displayName", claims.displayName());
        }
        return encoder.encode(JwtEncoderParameters.from(header, set.build())).getTokenValue();
    }

    public Duration ttl() {
        return ttl;
    }
}
