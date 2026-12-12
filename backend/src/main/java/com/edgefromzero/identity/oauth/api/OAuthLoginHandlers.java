package com.edgefromzero.identity.oauth.api;

import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.identity.oauth.application.OAuthRefusedException;
import com.edgefromzero.identity.oauth.application.OAuthSignIn;
import com.edgefromzero.identity.oauth.infrastructure.ProviderProfiles;
import com.edgefromzero.identity.session.api.RefreshCookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

/**
 * The end of the callback. Success: the refresh cookie and {@code 302 /auth/complete} (the SPA then calls refresh), or,
 * for an account with TOTP, no cookie and {@code /auth/complete#mfaTicket=…} (a fragment never reaches a server).
 * Every refusal, whatever its cause, is the same {@code 302 /auth/complete?error=OAUTH_FAILED}, except a login that
 * would create an account while registration is closed: {@code ?error=REGISTRATION_CLOSED} (ADM-05).
 */
@Component
public class OAuthLoginHandlers implements AuthenticationSuccessHandler, AuthenticationFailureHandler {

    static final String ERROR_CODE = "OAUTH_FAILED";
    static final String REGISTRATION_CLOSED = "REGISTRATION_CLOSED";
    private static final Logger LOG = LoggerFactory.getLogger(OAuthLoginHandlers.class);

    private final OAuthSignIn signIn;
    private final ClientIpResolver clientIps;
    private final String completeUrl;

    OAuthLoginHandlers(
            OAuthSignIn signIn, ClientIpResolver clientIps, @Value("${platform.public-url}") String publicUrl) {
        this.signIn = signIn;
        this.clientIps = clientIps;
        var base = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
        this.completeUrl = base + "/auth/complete";
    }

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request, HttpServletResponse response, Authentication authentication)
            throws IOException {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        try {
            var profile = ProviderProfiles.of((OAuth2AuthenticationToken) authentication)
                    .orElseThrow(() -> new OAuthRefusedException(OAuthRefusedException.Reason.PROVIDER_ERROR));
            var outcome = signIn.signIn(profile, request.getHeader(HttpHeaders.USER_AGENT), clientIps.resolve(request));
            switch (outcome) {
                case OAuthSignIn.Authenticated authenticated -> {
                    RefreshCookie.write(response, authenticated.session().refreshToken());
                    response.sendRedirect(completeUrl);
                }
                case OAuthSignIn.MfaRequired required ->
                    response.sendRedirect(completeUrl + "#mfaTicket=" + required.ticket());
            }
        } catch (OAuthRefusedException refused) {
            LOG.info("OAuth sign-in refused: {}", refused.reason());
            if (refused.reason() == OAuthRefusedException.Reason.REGISTRATION_CLOSED) {
                response.sendRedirect(completeUrl + "?error=" + REGISTRATION_CLOSED);
                return;
            }
            fail(response);
        } catch (RuntimeException unexpected) {
            LOG.error("OAuth sign-in failed", unexpected);
            fail(response);
        }
    }

    @Override
    public void onAuthenticationFailure(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException exception)
            throws IOException {
        var code = exception instanceof OAuth2AuthenticationException oauth
                ? oauth.getError().getErrorCode()
                : "-";
        var cause = exception.getCause() == null
                ? "-"
                : exception.getCause().getClass().getSimpleName();
        LOG.info(
                "OAuth callback failed: {} code={} cause={}",
                exception.getClass().getSimpleName(),
                code,
                cause);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        fail(response);
    }

    private void fail(HttpServletResponse response) throws IOException {
        response.sendRedirect(completeUrl + "?error=" + ERROR_CODE);
    }
}
