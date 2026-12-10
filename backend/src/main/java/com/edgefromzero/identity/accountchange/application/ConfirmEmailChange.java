package com.edgefromzero.identity.accountchange.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.identity.IdentityModuleConfig;
import com.edgefromzero.identity.account.application.AccountConflictException;
import com.edgefromzero.identity.account.application.AccountStore;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.account.domain.EmailAddress;
import com.edgefromzero.identity.account.domain.RegistrationRejectedException;
import com.edgefromzero.identity.onetimetoken.application.OneTimeTokenStore;
import com.edgefromzero.identity.onetimetoken.domain.OneTimeToken;
import com.edgefromzero.identity.onetimetoken.domain.TokenPurpose;
import com.edgefromzero.identity.role.application.RoleChangeEvents;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IDN-07: the member opens the link sent to the new address. One transaction consumes the token (one conditional
 * {@code UPDATE}, so two parallel requests cannot both win), checks that nobody took the address meanwhile, stores it as
 * verified and writes the event and the audit entry. A failure rolls the token back. An unknown, used or expired token
 * is {@code TOKEN_INVALID}; a taken address is {@code EMAIL_TAKEN}, also when the unique index decides the race.
 */
@Service
public class ConfirmEmailChange {

    private final OneTimeTokenStore tokens;
    private final ChangeAccounts accounts;
    private final AccountStore accountStore;
    private final OutboxPublisher outbox;
    private final AuditRecorder audit;
    private final ObjectMapper json;
    private final Clock clock;

    public ConfirmEmailChange(
            OneTimeTokenStore tokens,
            ChangeAccounts accounts,
            AccountStore accountStore,
            OutboxPublisher outbox,
            AuditRecorder audit,
            ObjectMapper json,
            Clock clock) {
        this.tokens = tokens;
        this.accounts = accounts;
        this.accountStore = accountStore;
        this.outbox = outbox;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
    }

    @Transactional
    public void confirm(String rawToken, String ip) {
        var now = clock.instant();
        var consumed = tokens.consumeWithData(OneTimeToken.hash(rawToken), TokenPurpose.CHANGE_EMAIL, now)
                .orElseThrow(ConfirmEmailChange::invalid);
        var newEmail = newEmail(consumed.dataJson());
        var subject = accounts.lockLive(consumed.userId()).orElseThrow(ConfirmEmailChange::invalid);
        if (accountStore.findLiveByEmail(newEmail).isPresent()) {
            throw taken();
        }
        var status = subject.status().afterEmailVerified();
        try {
            accounts.changeEmail(subject.id(), newEmail.value(), status, now);
        } catch (AccountConflictException conflict) {
            throw taken();
        }
        var changed = new ArrayList<String>();
        changed.add("email");
        if (status != subject.status()) {
            changed.add("status");
        }
        outbox.publish(
                IdentityModuleConfig.SCHEMA,
                RoleChangeEvents.USER_CHANGED,
                1,
                new RoleChangeEvents.UserChanged(subject.id(), changed));
        audit.record(
                IdentityModuleConfig.SCHEMA,
                new AuditEntry(
                        subject.id(),
                        subject.handle(),
                        AccountChangeEvents.EMAIL_AUDIT_ACTION,
                        "user",
                        subject.id().toString(),
                        ip,
                        null,
                        Map.of("emailVerified", true),
                        now));
    }

    private EmailAddress newEmail(String dataJson) {
        try {
            return new EmailAddress(json.readTree(dataJson).path("newEmail").asText(null));
        } catch (JsonProcessingException | RegistrationRejectedException | IllegalArgumentException e) {
            throw invalid();
        }
    }

    private static BusinessException invalid() {
        return new BusinessException(IdentityErrorCode.TOKEN_INVALID, "This link is invalid or expired.");
    }

    private static BusinessException taken() {
        return new BusinessException(IdentityErrorCode.EMAIL_TAKEN, "This email address is already in use.");
    }
}
