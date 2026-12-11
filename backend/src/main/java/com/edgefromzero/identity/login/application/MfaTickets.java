package com.edgefromzero.identity.login.application;

import com.edgefromzero.identity.onetimetoken.application.OneTimeTokenStore;
import com.edgefromzero.identity.onetimetoken.domain.OneTimeToken;
import com.edgefromzero.identity.onetimetoken.domain.TokenPurpose;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Issues the 5-minute single-use ticket that stands in for the password while the second factor is asked (IDN-09 consumes it). */
@Service
public class MfaTickets {

    public static final Duration LIFETIME = Duration.ofMinutes(5);

    private final OneTimeTokenStore tokens;

    public MfaTickets(OneTimeTokenStore tokens) {
        this.tokens = tokens;
    }

    /** Stores the ticket's hash and returns the raw ticket for the response. */
    public String issue(UUID userId, Instant now) {
        var issued = OneTimeToken.issue(TokenPurpose.MFA_TICKET, userId, null, now, LIFETIME);
        tokens.save(issued.token());
        return issued.raw();
    }
}
