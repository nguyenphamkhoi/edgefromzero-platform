package com.edgefromzero.identity.role.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.identity.IdentityModuleConfig;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.role.application.RoleChangeEvents.UserChanged;
import com.edgefromzero.identity.role.domain.RoleSet;
import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * An Administrator sets the roles of an account (IDN-10), in one transaction with the audit entry and the
 * {@code identity.user.changed} event. The change shows in the account's next token; no session is revoked.
 */
@Service
public class ChangeRoles {

    /** The account's roles after the call, sorted by name. */
    public record Result(UUID userId, List<String> roles) {}

    private final RoleStore store;
    private final OutboxPublisher outbox;
    private final AuditRecorder audit;
    private final Clock clock;

    public ChangeRoles(RoleStore store, OutboxPublisher outbox, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.outbox = outbox;
        this.audit = audit;
        this.clock = clock;
    }

    @PreAuthorize("hasAuthority('ROLE_ASSIGN')")
    @Transactional
    public Result change(UUID actorId, UUID targetId, Collection<String> requested, String ip) {
        var wanted = RoleSet.parse(requested)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.VALIDATION_FAILED, "Unknown role."));
        var target = store.findLive(targetId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "Account not found."));
        var current = store.rolesOf(targetId);
        if (current.equals(wanted)) {
            return result(targetId, current);
        }
        if (current.contains(Role.ADMIN) && !wanted.contains(Role.ADMIN)) {
            store.lockAdministratorRows();
            if (store.countLiveAdministrators() <= 1) {
                throw new LastAdministratorException();
            }
        }
        var actor = store.findLive(actorId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.FORBIDDEN, "You are not allowed to do this."));
        store.replaceRoles(targetId, current, wanted, actorId.toString());
        outbox.publish(
                IdentityModuleConfig.SCHEMA,
                RoleChangeEvents.USER_CHANGED,
                1,
                new UserChanged(target.id(), List.of("roles")));
        audit.record(
                IdentityModuleConfig.SCHEMA,
                new AuditEntry(
                        actorId,
                        actor.handle(),
                        RoleChangeEvents.AUDIT_ACTION,
                        "user",
                        targetId.toString(),
                        ip,
                        Map.of("roles", names(current)),
                        Map.of("roles", names(wanted)),
                        clock.instant()));
        return result(targetId, wanted);
    }

    private static Result result(UUID userId, Set<Role> roles) {
        return new Result(userId, names(roles));
    }

    private static List<String> names(Set<Role> roles) {
        return roles.stream().map(Role::name).sorted().toList();
    }
}
