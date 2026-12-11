package com.edgefromzero.notification.newsletter.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.notification.email.domain.NotificationErrorCode;
import com.edgefromzero.notification.newsletter.domain.ConfirmToken;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * NTF-06: the Double opt-in. The SPA reads the token from the link's fragment and POSTs it (ADR 0026); one conditional
 * update confirms the pending row, so of two parallel uses exactly one succeeds. An unknown, used or expired token is
 * {@code 400 NEWSLETTER_TOKEN_INVALID}. The token is never logged.
 */
@Service
public class ConfirmSubscription {

    /** The answer's status: the only one a successful confirmation gives. */
    public static final String CONFIRMED = "CONFIRMED";

    private final NewsletterSubscriberStore store;
    private final Clock clock;

    public ConfirmSubscription(NewsletterSubscriberStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    @Transactional
    public String confirmNewsletterSubscription(String rawToken) {
        if (!ConfirmToken.plausible(rawToken) || !store.confirm(ConfirmToken.hash(rawToken), clock.instant())) {
            throw new BusinessException(
                    NotificationErrorCode.NEWSLETTER_TOKEN_INVALID,
                    "This confirmation link is not valid any more. Subscribe again to get a new one.");
        }
        return CONFIRMED;
    }
}
