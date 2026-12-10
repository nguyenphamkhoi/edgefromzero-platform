package com.edgefromzero.app;

import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ProblemResponseWriter;
import com.edgefromzero.common.web.MfaRequiredFilter;
import com.edgefromzero.common.web.RateLimitFilter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.oauth2.client.OAuth2LoginConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;

/**
 * Security baseline: everything under {@code /api/**} needs authentication except {@code /api/v1/public/**} and
 * {@code /api/v1/auth/**}; the probes and the JWKS are public. Stateless, CSRF off (bearer tokens; the refresh cookie is
 * {@code SameSite=Lax} and its endpoints are POST). Bearer tokens are verified by the resource server with identity's JwtDecoder (IDN-17).
 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            ProblemResponseWriter problems,
            RateLimitFilter rateLimit,
            ObjectProvider<Customizer<OAuth2LoginConfigurer<HttpSecurity>>> oauthLogin)
            throws Exception {
        AuthenticationEntryPoint entryPoint = (request, response, exception) ->
                problems.write(response, CommonErrorCode.UNAUTHENTICATED, "Authentication is required.");
        AccessDeniedHandler accessDenied = (request, response, exception) ->
                problems.write(response, CommonErrorCode.FORBIDDEN, "You are not allowed to do this.");
        http.csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                // After every authentication filter, so the account bucket can key on the token's sub.
                .addFilterAfter(rateLimit, AnonymousAuthenticationFilter.class)
                // A staff token without a second factor reaches only /me, /auth and /public (ADR 0008).
                .addFilterAfter(new MfaRequiredFilter(problems), RateLimitFilter.class)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.requestMatchers(
                                "/livez", "/readyz", "/.well-known/jwks.json", "/api/v1/public/**", "/api/v1/auth/**")
                        .permitAll()
                        .requestMatchers("/api/**")
                        .authenticated()
                        .anyRequest()
                        .permitAll())
                .oauth2ResourceServer(resource -> resource.jwt(Customizer.withDefaults())
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(accessDenied))
                .exceptionHandling(handling ->
                        handling.authenticationEntryPoint(entryPoint).accessDeniedHandler(accessDenied));
        // IDN-08: login with an outside provider, supplied by the identity module.
        var oauthLoginCustomizer = oauthLogin.getIfAvailable();
        if (oauthLoginCustomizer != null) {
            http.oauth2Login(oauthLoginCustomizer);
        }
        return http.build();
    }
}
