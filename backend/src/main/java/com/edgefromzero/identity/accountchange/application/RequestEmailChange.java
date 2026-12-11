package com.edgefromzero.identity.accountchange.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.identity.IdentityModuleConfig;
import com.edgefromzero.identity.account.application.AccountStore;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.account.application.RegistrationEvents;
import com.edgefromzero.identity.account.domain.EmailAddress;
import com.edgefromzero.identity.account.domain.RegistrationRejectedException;
import com.edgefromzero.identity.accountchange.application.AccountChangeEvents.EmailChangeRequested;
import com.edgefromzero.identity.onetimetoken.application.OneTimeTokenStore;
import com.edgefromzero.identity.onetimetoken.domain.OneTimeToken;
import com.edgefromzero.identity.onetimetoken.domain.TokenPurpose;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IDN-07: the signed-in member asks to change the email address. The answer is always {@code 202}: when another live
 * account holds the new address, that account gets the "already registered" email and no link is made (plan decision
 * 26), so the answer does not tell who is registered. Not transactional itself; {@link Issuer} writes the token and the
 * event in one transaction.
 */
@Service
public class RequestEmailChange {

    private final CurrentPasswordGate gate;
    private final Issuer issuer;

    public RequestEmailChange(CurrentPasswordGate gate, Issuer issuer) {
        this.gate = gate;
        this.issuer = issuer;
    }

    public void request(java.util.UUID userId, String rawNewEmail, String currentPassword) {
        EmailAddress newEmail;
        try {
            newEmail = new EmailAddress(rawNewEmail);
        } catch (RegistrationRejectedException rejected) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, rejected.getMessage());
        }
        var subject = gate.check(userId, currentPassword);
        if (subject.email().equals(newEmail.value())) {
            throw new BusinessException(IdentityErrorCode.EMAIL_UNCHANGED, "This is already your email address.");
        }
        issuer.issue(subject, newEmail);
    }

    /** The database part, in one transaction. */
    @Service
    public static class Issuer {

        private final AccountStore accountStore;
        private final OneTimeTokenStore tokens;
        private final OutboxPublisher outbox;
        private final ObjectMapper json;
        private final Clock clock;
        private final String publicUrl;

        public Issuer(
                AccountStore accountStore,
                OneTimeTokenStore tokens,
                OutboxPublisher outbox,
                ObjectMapper json,
                Clock clock,
                @Value("${platform.public-url}") String publicUrl) {
            this.accountStore = accountStore;
            this.tokens = tokens;
            this.outbox = outbox;
            this.json = json;
            this.clock = clock;
            this.publicUrl = publicUrl;
        }

        @Transactional
        public void issue(ChangeAccounts.Subject subject, EmailAddress newEmail) {
            var holder = accountStore.findLiveByEmail(newEmail);
            if (holder.isPresent()) {
                outbox.publishSensitive(
                        IdentityModuleConfig.SCHEMA,
                        RegistrationEvents.REGISTRATION_REPEATED,
                        1,
                        new RegistrationEvents.RegistrationRepeated(
                                holder.get().id(),
                                newEmail.value(),
                                holder.get().displayName()));
                return;
            }
            var now = clock.instant();
            tokens.expireUnused(subject.id(), TokenPurpose.CHANGE_EMAIL, now);
            var issued = OneTimeToken.issue(
                    TokenPurpose.CHANGE_EMAIL,
                    subject.id(),
                    data(newEmail),
                    now,
                    AccountChangeEvents.EMAIL_CHANGE_LIFETIME);
            tokens.save(issued.token());
            outbox.publishSensitive(
                    IdentityModuleConfig.SCHEMA,
                    AccountChangeEvents.EMAIL_CHANGE_REQUESTED,
                    1,
                    new EmailChangeRequested(
                            subject.id(),
                            subject.email(),
                            newEmail.value(),
                            subject.displayName(),
                            AccountChangeEvents.confirmLink(publicUrl, issued.raw()),
                            issued.token().expiresAt()));
        }

        private String data(EmailAddress newEmail) {
            try {
                return json.writeValueAsString(Map.of("newEmail", newEmail.value()));
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("Cannot write the token data", e);
            }
        }
    }
}
