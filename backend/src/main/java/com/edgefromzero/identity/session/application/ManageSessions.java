package com.edgefromzero.identity.session.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.identity.session.domain.DeviceLabel;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** IDN-14: the member lists the devices where the account is signed in and ends one of them. */
@Service
public class ManageSessions {

    /** Sessions die after 30 days unused, so no paging is needed; the list is capped as a safety net. */
    static final int MAX_LISTED = 100;

    /** One row of the list; {@code current} is the session of the token that asked. */
    public record MySession(
            UUID id, String device, @Nullable String ip, Instant createdAt, Instant lastUsedAt, boolean current) {}

    private final MySessionStore store;
    private final SessionStore subjects;
    private final AuditRecorder audit;
    private final Clock clock;

    public ManageSessions(MySessionStore store, SessionStore subjects, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.subjects = subjects;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<MySession> list(UUID userId, UUID currentSessionId) {
        return store.findLive(userId, clock.instant(), MAX_LISTED).stream()
                .map(row -> new MySession(
                        row.id(),
                        DeviceLabel.of(row.userAgent()),
                        row.ip(),
                        row.createdAt(),
                        row.lastUsedAt(),
                        row.id().equals(currentSessionId)))
                .toList();
    }

    /**
     * Revokes one session of the member and audits it ({@code session.revoked}); an unknown, already revoked or
     * another member's session is the same {@code 404}.
     */
    @Transactional
    public void revoke(UUID userId, UUID sessionId, String ip) {
        var now = clock.instant();
        var revoked = store.revokeOwned(userId, sessionId, now)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "Session not found."));
        var label =
                subjects.findSubject(userId).map(SessionStore.Subject::handle).orElse(userId.toString());
        audit.record(
                "identity",
                new AuditEntry(
                        userId,
                        label,
                        "session.revoked",
                        "session",
                        sessionId.toString(),
                        ip,
                        null,
                        Map.of("device", DeviceLabel.of(revoked.userAgent())),
                        now));
    }
}
