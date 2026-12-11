package com.edgefromzero.identity.emailverification.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.identity.IdentityModuleConfig;
import com.edgefromzero.identity.account.application.IdentityErrorCode;
import com.edgefromzero.identity.onetimetoken.application.OneTimeTokenStore;
import com.edgefromzero.identity.onetimetoken.domain.OneTimeToken;
import com.edgefromzero.identity.onetimetoken.domain.TokenPurpose;
import com.edgefromzero.identity.role.application.RoleChangeEvents;
import java.time.Clock;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IDN-02: the Member opens the emailed link. One transaction consumes the token (one conditional {@code UPDATE}, so two
 * parallel requests cannot both win), marks the address verified and publishes {@code identity.user.changed} when the
 * status moved. An unknown, used or expired token gets the same {@code TOKEN_INVALID}.
 */
@Service
public class VerifyEmail {

    private final OneTimeTokenStore tokens;
    private final VerificationAccounts accounts;
    private final OutboxPublisher outbox;
    private final Clock clock;

    public VerifyEmail(OneTimeTokenStore tokens, VerificationAccounts accounts, OutboxPublisher outbox, Clock clock) {
        this.tokens = tokens;
        this.accounts = accounts;
        this.outbox = outbox;
        this.clock = clock;
    }

    @Transactional
    public void verify(String rawToken) {
        var now = clock.instant();
        var userId = tokens.consume(OneTimeToken.hash(rawToken), TokenPurpose.VERIFY_EMAIL, now)
                .orElseThrow(VerifyEmail::invalid);
        var current = accounts.lockLiveStatus(userId).orElseThrow(VerifyEmail::invalid); // rolls the token back
        var next = current.afterEmailVerified();
        accounts.markVerified(userId, next, now);
        if (next != current) {
            outbox.publish(
                    IdentityModuleConfig.SCHEMA,
                    RoleChangeEvents.USER_CHANGED,
                    1,
                    new RoleChangeEvents.UserChanged(userId, List.of("status")));
        }
    }

    private static BusinessException invalid() {
        return new BusinessException(IdentityErrorCode.TOKEN_INVALID, "This link is invalid or expired.");
    }
}
