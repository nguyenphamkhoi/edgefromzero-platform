package com.edgefromzero.identity.session.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.role.domain.RolePermissions;
import com.edgefromzero.identity.session.domain.RefreshTokenSecret;
import com.edgefromzero.identity.token.application.AccessTokenClaims;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Starts a session for an account that proved who it is (password, OAuth, second factor): one {@code sessions} row, the
 * first refresh token (hash only), {@code users.last_login_at}, and the access token. Writing the cookie is the caller's
 * job ({@code RefreshCookie}). Reused by every login path (IDN-03, IDN-08, IDN-09).
 */
@Service
public class SessionStarter {

    public static final Duration REFRESH_LIFETIME = Duration.ofDays(30);
    static final int MAX_USER_AGENT = 255;
    static final int MAX_IP = 45;

    /** The facts of the request; {@code userAgent} and {@code ip} may be null. */
    public record Request(UUID userId, String userAgent, String ip, boolean mfaPassed) {}

    /** A started session: the access token with its lifetime in seconds, and the raw refresh token for the cookie. */
    public record Started(UUID sessionId, String accessToken, long expiresIn, String refreshToken) {

        @Override
        public String toString() {
            return "Started[sessionId=" + sessionId + ", accessToken=***, refreshToken=***]";
        }
    }

    private final SessionStore store;
    private final AccessTokenIssuer accessTokens;
    private final Clock clock;

    public SessionStarter(SessionStore store, AccessTokenIssuer accessTokens, Clock clock) {
        this.store = store;
        this.accessTokens = accessTokens;
        this.clock = clock;
    }

    @Transactional
    public Started start(Request request) {
        var now = clock.instant();
        // The account may have been deleted since the caller checked it: refused like any wrong credential.
        var subject = store.findSubject(request.userId())
                .orElseThrow(() ->
                        new BusinessException(IdentityErrorCode.INVALID_CREDENTIALS, "Email or password is wrong."));
        var sessionId = Ids.newId();
        store.insertSession(
                sessionId,
                request.userId(),
                truncate(request.userAgent(), MAX_USER_AGENT),
                truncate(request.ip(), MAX_IP),
                request.mfaPassed(),
                now);
        var refresh = RefreshTokenSecret.generate();
        store.insertRefreshToken(refresh.hash(), sessionId, now, now.plus(REFRESH_LIFETIME));
        store.markLogin(request.userId(), now);
        var access = accessToken(request.userId(), sessionId, subject, request.mfaPassed());
        return new Started(sessionId, access, accessTokenTtlSeconds(), refresh.raw());
    }

    long accessTokenTtlSeconds() {
        return accessTokens.ttl().toSeconds();
    }

    /** An access token from the account's current state (roles, verification) and the session's second-factor flag. */
    String accessToken(UUID userId, UUID sessionId, SessionStore.Subject subject, boolean mfaPassed) {
        var roles = subject.roles().stream().map(Enum::name).sorted().toList();
        var permissions = RolePermissions.permissionNames(subject.roles(), subject.emailVerified(), mfaPassed);
        return accessTokens.issue(new AccessTokenClaims(
                userId, sessionId, roles, permissions, mfaPassed, subject.handle(), subject.displayName()));
    }

    static String truncate(String value, int maxCharacters) {
        if (value == null || value.codePointCount(0, value.length()) <= maxCharacters) {
            return value;
        }
        return value.substring(0, value.offsetByCodePoints(0, maxCharacters));
    }
}
