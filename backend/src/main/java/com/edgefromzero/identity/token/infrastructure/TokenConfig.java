package com.edgefromzero.identity.token.infrastructure;

import com.edgefromzero.identity.signingkey.application.SigningKeys;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;

/** The JWT encoder, decoder and issuer over the signing keys (ADR 0005); the decoder is the resource server's. */
@Configuration(proxyBeanMethods = false)
public class TokenConfig {

    private static final Duration CLOCK_SKEW = Duration.ofSeconds(30);

    @Bean
    JwtEncoder jwtEncoder(SigningKeys keys) {
        JWKSource<SecurityContext> source = (selector, context) -> selector.select(new JWKSet(keys.activeKey()));
        return new NimbusJwtEncoder(source);
    }

    /** Accepts tokens signed by an {@code ACTIVE} or {@code RETIRING} key and checks issuer, audience and expiry. */
    @Bean
    JwtDecoder jwtDecoder(SigningKeys keys, @Value("${platform.public-url}") String issuer) {
        JWKSource<SecurityContext> source = (selector, context) -> selector.select(keys.publishedKeys());
        var processor = new DefaultJWTProcessor<SecurityContext>();
        processor.setJWSKeySelector(new JWSVerificationKeySelector<>(JWSAlgorithm.RS256, source));
        var decoder = new NimbusJwtDecoder(processor);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                new JwtTimestampValidator(CLOCK_SKEW),
                new JwtIssuerValidator(issuer),
                new JwtClaimValidator<List<String>>(
                        "aud", aud -> aud != null && aud.contains(AccessTokenIssuer.AUDIENCE))));
        return decoder;
    }

    @Bean
    AccessTokenIssuer accessTokenIssuer(
            JwtEncoder encoder,
            SigningKeys keys,
            Clock clock,
            @Value("${platform.public-url}") String issuer,
            @Value("${platform.identity.access-token-ttl:PT15M}") Duration ttl) {
        return new AccessTokenIssuer(encoder, keys, clock, issuer, ttl);
    }

    /** Authorities are the permissions of the {@code perms} claim, without a prefix (authorize by permission only). */
    @Bean
    JwtAuthenticationConverter jwtAuthenticationConverter() {
        var authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName("perms");
        authorities.setAuthorityPrefix("");
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }
}
