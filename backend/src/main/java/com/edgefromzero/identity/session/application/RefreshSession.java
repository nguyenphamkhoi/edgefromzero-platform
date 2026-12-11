package com.edgefromzero.identity.session.application;

import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.identity.sanction.application.ActiveBans;
import com.edgefromzero.identity.session.domain.RefreshTokenSecret;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IDN-04 (ADR 0006): exchanges a refresh token for a new access token and a new refresh token. One transaction under the
 * token row's lock, so of parallel calls with one token exactly one wins. A used token presented within the race window is
 * a second tab (refused, nothing revoked); later it is theft: the session is revoked and audited. Refusals are results,
 * not exceptions, because the revocation must commit.
 */
@Service
public class RefreshSession {

    /** The request: the raw cookie value (may be null) and the caller's address. */
    public record Command(String refreshToken, String ip) {

        @Override
        public String toString() {
            return "Command[***]";
        }
    }

    public sealed interface Result {}

    /** Success: the new access token and the raw new refresh token for the cookie. */
    public record Rotated(String accessToken, long expiresIn, String refreshToken) implements Result {

        @Override
        public String toString() {
            return "Rotated[***]";
        }
    }

    /** Missing, unknown, expired, raced, revoked session, deleted or actively banned account: nothing changes, no cookie. */
    public record Invalid() implements Result {}

    /** A used token presented after the race window: the session is revoked. */
    public record Reused(UUID sessionId) implements Result {}

    private final RefreshTokenStore tokens;
    private final SessionStore sessions;
    private final SessionStarter starter;
    private final AuditRecorder audit;
    private final Clock clock;
    private final Duration raceWindow;
    private final ActiveBans bans;

    public RefreshSession(
            RefreshTokenStore tokens,
            SessionStore sessions,
            SessionStarter starter,
            AuditRecorder audit,
            Clock clock,
            @Value("${platform.identity.refresh-race-window:PT10S}") Duration raceWindow,
            ActiveBans bans) {
        this.tokens = tokens;
        this.sessions = sessions;
        this.starter = starter;
        this.audit = audit;
        this.clock = clock;
        this.raceWindow = raceWindow;
        this.bans = bans;
    }

    @Transactional
    public Result refresh(Command command) {
        if (command.refreshToken() == null || command.refreshToken().isBlank()) {
            return new Invalid();
        }
        var now = clock.instant();
        var found = tokens.lockByHash(RefreshTokenSecret.hash(command.refreshToken()));
        if (found.isEmpty()) {
            return new Invalid();
        }
        var row = found.get();
        if (row.sessionRevokedAt() != null) {
            return new Invalid();
        }
        if (row.usedAt() != null) {
            if (now.isBefore(row.usedAt().plus(raceWindow))) {
                return new Invalid();
            }
            tokens.revokeSession(row.sessionId(), now);
            audit.record(
                    "identity",
                    new AuditEntry(
                            null,
                            "system",
                            "session.token-reused",
                            "user",
                            row.userId().toString(),
                            command.ip(),
                            null,
                            Map.of("sessionId", row.sessionId().toString()),
                            now));
            return new Reused(row.sessionId());
        }
        if (!row.expiresAt().isAfter(now)) {
            return new Invalid();
        }
        var subject = sessions.findSubject(row.userId());
        if (subject.isEmpty() || bans.isBanned(row.userId(), now)) {
            return new Invalid();
        }
        var next = RefreshTokenSecret.generate();
        tokens.markUsed(row.tokenHash(), now, next.hash());
        sessions.insertRefreshToken(next.hash(), row.sessionId(), now, now.plus(SessionStarter.REFRESH_LIFETIME));
        tokens.touchSession(row.sessionId(), now, SessionStarter.truncate(command.ip(), SessionStarter.MAX_IP));
        var access = starter.accessToken(row.userId(), row.sessionId(), subject.get(), row.mfaPassed());
        return new Rotated(access, starter.accessTokenTtlSeconds(), next.raw());
    }
}
