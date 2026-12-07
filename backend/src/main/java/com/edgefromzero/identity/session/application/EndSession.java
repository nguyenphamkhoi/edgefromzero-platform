package com.edgefromzero.identity.session.application;

import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.identity.session.domain.RefreshTokenSecret;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IDN-05: ends the session of one browser (the holder of its refresh cookie) or every session of an account. Both are
 * idempotent: a missing, unknown or already revoked session changes nothing and is not an error.
 */
@Service
public class EndSession {

    private final RefreshTokenStore tokens;
    private final SessionStore sessions;
    private final AuditRecorder audit;
    private final Clock clock;

    public EndSession(RefreshTokenStore tokens, SessionStore sessions, AuditRecorder audit, Clock clock) {
        this.tokens = tokens;
        this.sessions = sessions;
        this.audit = audit;
        this.clock = clock;
    }

    /** Revokes the session the raw cookie value belongs to (any of its tokens, used or not); a null cookie does nothing. */
    @Transactional
    public void logout(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        tokens.lockByHash(RefreshTokenSecret.hash(rawRefreshToken))
                .ifPresent(row -> tokens.revokeSession(row.sessionId(), clock.instant()));
    }

    /** Revokes every live session of the member and audits it ({@code session.all-revoked}). */
    @Transactional
    public void logoutEverywhere(UUID userId, String ip) {
        var now = clock.instant();
        var revoked = tokens.revokeAllSessions(userId, now);
        var label =
                sessions.findSubject(userId).map(SessionStore.Subject::handle).orElse(userId.toString());
        audit.record(
                "identity",
                new AuditEntry(
                        userId,
                        label,
                        "session.all-revoked",
                        "user",
                        userId.toString(),
                        ip,
                        null,
                        Map.of("revokedSessions", revoked),
                        now));
    }
}
