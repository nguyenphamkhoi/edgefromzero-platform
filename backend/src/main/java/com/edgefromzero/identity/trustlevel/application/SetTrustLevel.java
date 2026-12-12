package com.edgefromzero.identity.trustlevel.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.identity.IdentityModuleConfig;
import com.edgefromzero.identity.trustlevel.domain.TrustLevels;
import com.edgefromzero.identity.trustlevel.domain.TrustLevels.Setting;
import java.time.Clock;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IDN-15: an Administrator sets an account's trust level and lock. Level 3 is always stored locked; {@code locked: false}
 * below 3 lets the next night recompute it. A change writes the row, the {@code identity.user.changed} event and the
 * audit entry in one transaction; a request that changes nothing writes nothing. Only the account row is locked, so
 * the identity lock order (Administrator rows, then the account row) is kept.
 */
@Service
public class SetTrustLevel {

    private final TrustLevelStore store;
    private final OutboxPublisher outbox;
    private final AuditRecorder audit;
    private final Clock clock;

    public SetTrustLevel(TrustLevelStore store, OutboxPublisher outbox, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.outbox = outbox;
        this.audit = audit;
        this.clock = clock;
    }

    @PreAuthorize("hasAuthority('USER_MANAGE')")
    @Transactional
    public Setting set(UUID actorId, UUID targetId, int level, boolean locked, String ip) {
        Setting wanted;
        try {
            wanted = TrustLevels.override(level, locked);
        } catch (IllegalArgumentException e) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "level must be 0 to 3.");
        }
        var target = store.lockLive(targetId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "Account not found."));
        if (target.setting().equals(wanted)) {
            return wanted;
        }
        var actor = store.findLive(actorId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.FORBIDDEN, "You are not allowed to do this."));
        var now = clock.instant();
        store.set(targetId, wanted, now, actorId.toString());
        outbox.publish(
                IdentityModuleConfig.SCHEMA, TrustLevelEvents.USER_CHANGED, 1, TrustLevelEvents.changed(targetId));
        audit.record(
                IdentityModuleConfig.SCHEMA,
                new AuditEntry(
                        actor.id(),
                        actor.handle(),
                        TrustLevelEvents.AUDIT_ACTION,
                        "user",
                        targetId.toString(),
                        ip,
                        TrustLevelEvents.state(target.setting()),
                        TrustLevelEvents.state(wanted),
                        now));
        return wanted;
    }
}
