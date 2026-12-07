package com.edgefromzero.identity.bootstrap.application;

import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.identity.IdentityModuleConfig;
import com.edgefromzero.identity.account.application.AccountStore;
import com.edgefromzero.identity.account.domain.Account;
import com.edgefromzero.identity.account.domain.AccountStatus;
import com.edgefromzero.identity.account.domain.DisplayName;
import com.edgefromzero.identity.account.domain.EmailAddress;
import com.edgefromzero.identity.account.domain.Handle;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.onetimetoken.application.OneTimeTokenStore;
import com.edgefromzero.identity.onetimetoken.domain.OneTimeToken;
import com.edgefromzero.identity.onetimetoken.domain.TokenPurpose;
import com.edgefromzero.identity.passwordreset.application.PasswordResetEvents;
import com.edgefromzero.identity.role.application.RoleChangeEvents;
import com.edgefromzero.identity.role.application.RoleStore;
import java.time.Clock;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IDN-06 (from OPS-04): the first Administrator of an empty platform. Runs only while no live account holds ADMIN, so the
 * variable cannot be used to take over a running site. The live account with the configured address gets ADMIN, or a new
 * account without a password is created; unless a live invitation exists, an invitation link is issued. Idempotent.
 */
@Service
public class BootstrapAdministrator {

    public static final String HANDLE = "efz_admin";
    public static final String DISPLAY_NAME = "Administrator";
    public static final String AUDIT_ACTION = "user.bootstrapped";

    private final AccountStore accounts;
    private final RoleStore roles;
    private final OneTimeTokenStore tokens;
    private final OutboxPublisher outbox;
    private final AuditRecorder audit;
    private final Clock clock;
    private final String publicUrl;

    public BootstrapAdministrator(
            AccountStore accounts,
            RoleStore roles,
            OneTimeTokenStore tokens,
            OutboxPublisher outbox,
            AuditRecorder audit,
            Clock clock,
            @Value("${platform.public-url}") String publicUrl) {
        this.accounts = accounts;
        this.roles = roles;
        this.tokens = tokens;
        this.outbox = outbox;
        this.audit = audit;
        this.clock = clock;
        this.publicUrl = publicUrl;
    }

    /** Returns true when it changed anything. */
    @Transactional
    public boolean run(String rawEmail) {
        if (rawEmail == null || rawEmail.isBlank()) {
            return false;
        }
        var email = new EmailAddress(rawEmail);
        roles.lockAdministratorRows();
        if (roles.countLiveAdministrators() > 0) {
            return false;
        }
        var now = clock.instant();
        UUID userId;
        var existing = accounts.findLiveByEmail(email);
        if (existing.isPresent()) {
            userId = existing.get().id();
            var from = roles.rolesOf(userId);
            var to = EnumSet.of(Role.ADMIN);
            to.addAll(from);
            roles.replaceRoles(userId, from, to, "system");
            outbox.publish(
                    IdentityModuleConfig.SCHEMA,
                    RoleChangeEvents.USER_CHANGED,
                    1,
                    new RoleChangeEvents.UserChanged(userId, List.of("roles")));
        } else {
            userId = Ids.newId();
            accounts.insert(
                    new Account(
                            userId,
                            email,
                            new Handle(HANDLE),
                            new DisplayName(DISPLAY_NAME),
                            AccountStatus.PENDING_VERIFICATION,
                            Set.of(Role.ADMIN, Role.MEMBER),
                            0,
                            now),
                    null);
        }
        if (!tokens.hasUsable(userId, TokenPurpose.INVITATION, now)) {
            var issued = OneTimeToken.issue(
                    TokenPurpose.INVITATION, userId, null, now, PasswordResetEvents.INVITATION_LIFETIME);
            tokens.save(issued.token());
            outbox.publishSensitive(
                    IdentityModuleConfig.SCHEMA,
                    PasswordResetEvents.INVITED,
                    1,
                    new PasswordResetEvents.Invited(
                            userId,
                            email.value(),
                            PasswordResetEvents.invitationLink(publicUrl, issued.raw()),
                            issued.token().expiresAt()));
        }
        audit.record(
                IdentityModuleConfig.SCHEMA,
                new AuditEntry(
                        null,
                        "system",
                        AUDIT_ACTION,
                        "user",
                        userId.toString(),
                        null,
                        null,
                        Map.of("roles", List.of("ADMIN", "MEMBER"), "existingAccount", existing.isPresent()),
                        now));
        return true;
    }
}
