package com.edgefromzero.notification.newsletter.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.identity.facade.MemberContacts;
import com.edgefromzero.notification.email.domain.NotificationErrorCode;
import java.time.Clock;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * NTF-06: a signed-in Member subscribes or unsubscribes in one click (Phase 2 plan decision 29). The address is the
 * verified one read through {@link MemberContacts}: no Double opt-in, the row is {@code CONFIRMED} at once and linked to
 * the Member; a form row of that address is linked and confirmed. Without a verified, live address subscribing is
 * {@code 409 NEWSLETTER_EMAIL_UNVERIFIED}. Both directions are idempotent. Own rows only; no audit entry (a Member's own
 * setting).
 */
@Service
public class MyNewsletter {

    /** The Member's setting: true while a row of theirs is {@code CONFIRMED}. */
    public record NewsletterSetting(boolean subscribed) {}

    private final NewsletterSubscriberStore store;
    private final MemberContacts contacts;
    private final Clock clock;

    public MyNewsletter(NewsletterSubscriberStore store, MemberContacts contacts, Clock clock) {
        this.store = store;
        this.contacts = contacts;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public NewsletterSetting getMyNewsletterSubscription(UUID member) {
        return new NewsletterSetting(store.isConfirmedFor(member, verifiedAddress(member)));
    }

    @Transactional
    public NewsletterSetting setMyNewsletterSubscription(UUID member, boolean subscribed) {
        var address = verifiedAddress(member);
        if (!subscribed) {
            store.unsubscribeMember(member, address, clock.instant());
            return new NewsletterSetting(false);
        }
        if (address == null) {
            throw new BusinessException(
                    NotificationErrorCode.NEWSLETTER_EMAIL_UNVERIFIED,
                    "Verify your email address before you subscribe to the newsletter.");
        }
        store.subscribeMember(member, address, clock.instant());
        return new NewsletterSetting(true);
    }

    @Nullable
    private String verifiedAddress(UUID member) {
        var email = contacts.emailsOf(Set.of(member)).get(member);
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}
