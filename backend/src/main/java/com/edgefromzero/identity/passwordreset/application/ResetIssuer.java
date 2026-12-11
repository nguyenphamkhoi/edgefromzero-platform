package com.edgefromzero.identity.passwordreset.application;

import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.identity.IdentityModuleConfig;
import com.edgefromzero.identity.onetimetoken.application.OneTimeTokenStore;
import com.edgefromzero.identity.onetimetoken.domain.OneTimeToken;
import com.edgefromzero.identity.onetimetoken.domain.TokenPurpose;
import com.edgefromzero.identity.passwordreset.application.PasswordResetEvents.PasswordResetRequested;
import java.time.Clock;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The database part of a reset request, in one transaction: old links expire, a new token and its event are written. */
@Service
public class ResetIssuer {

    private final OneTimeTokenStore tokens;
    private final OutboxPublisher outbox;
    private final Clock clock;
    private final String publicUrl;

    public ResetIssuer(
            OneTimeTokenStore tokens,
            OutboxPublisher outbox,
            Clock clock,
            @Value("${platform.public-url}") String publicUrl) {
        this.tokens = tokens;
        this.outbox = outbox;
        this.clock = clock;
        this.publicUrl = publicUrl;
    }

    @Transactional
    public void issue(UUID userId, String email, String displayName) {
        var now = clock.instant();
        tokens.expireUnused(userId, TokenPurpose.RESET_PASSWORD, now);
        var issued =
                OneTimeToken.issue(TokenPurpose.RESET_PASSWORD, userId, null, now, PasswordResetEvents.RESET_LIFETIME);
        tokens.save(issued.token());
        outbox.publishSensitive(
                IdentityModuleConfig.SCHEMA,
                PasswordResetEvents.PASSWORD_RESET_REQUESTED,
                1,
                new PasswordResetRequested(
                        userId,
                        email,
                        displayName,
                        PasswordResetEvents.resetLink(publicUrl, issued.raw()),
                        issued.token().expiresAt()));
    }
}
