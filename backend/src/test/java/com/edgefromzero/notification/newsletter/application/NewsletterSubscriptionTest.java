package com.edgefromzero.notification.newsletter.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edgefromzero.common.captcha.CaptchaVerifier;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.RateLimitedException;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.identity.facade.MemberContacts;
import com.edgefromzero.notification.FakeMemberContacts;
import com.edgefromzero.notification.email.domain.NotificationErrorCode;
import com.edgefromzero.notification.newsletter.FakeNewsletterSubscriberStore;
import com.edgefromzero.notification.newsletter.application.PendingSubscriptions.ConfirmationRequested;
import com.edgefromzero.notification.newsletter.domain.ConfirmToken;
import com.edgefromzero.notification.newsletter.domain.SubscriberStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class NewsletterSubscriptionTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final String IP = "203.0.113.7";
    private static final UUID ADA = UUID.fromString("0198a000-0000-7000-8000-000000000001");

    /** A clock the test moves forward. */
    static final class MovingClock extends Clock {
        Instant now = NOW;

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private final MovingClock clock = new MovingClock();
    private final FakeNewsletterSubscriberStore store = new FakeNewsletterSubscriberStore();
    private final OutboxPublisher outbox = mock(OutboxPublisher.class);
    private final CaptchaVerifier captcha = mock(CaptchaVerifier.class);
    private final Map<UUID, String> addresses = new HashMap<>();
    private final MemberContacts contacts = FakeMemberContacts.of(ids -> {
        var found = new HashMap<UUID, String>();
        ids.stream().filter(addresses::containsKey).forEach(id -> found.put(id, addresses.get(id)));
        return found;
    });
    private final PendingSubscriptions pending = new PendingSubscriptions(store, outbox, "https://beta.example.test/");
    private final RequestSubscription request;
    private final ConfirmSubscription confirm = new ConfirmSubscription(store, clock);
    private final MyNewsletter mine = new MyNewsletter(store, contacts, clock);
    private final NewsletterSubscribers subscribers = new NewsletterSubscribers(store, clock);

    NewsletterSubscriptionTest() {
        when(captcha.verify(any(), anyString())).thenReturn(true);
        request = new RequestSubscription(captcha, pending, clock);
    }

    private void ask(String email) {
        request.requestNewsletterSubscription(new RequestSubscription.Command(email, null, null), IP);
    }

    private ConfirmationRequested lastEvent() {
        var payload = ArgumentCaptor.forClass(Object.class);
        verify(outbox, org.mockito.Mockito.atLeastOnce())
                .publishSensitive(eq("notification"), eq(PendingSubscriptions.EVENT_TYPE), eq(1), payload.capture());
        return (ConfirmationRequested) payload.getValue();
    }

    private static String token(ConfirmationRequested event) {
        return event.link().substring(event.link().indexOf("#token=") + "#token=".length());
    }

    @Test
    void request_newAddress_insertsPendingNormalisedAndPublishesTheLinkInTheFragment() {
        ask("  Ada@Example.TEST ");

        var row = store.row("ada@example.test");
        assertThat(row.status).isEqualTo(SubscriberStatus.PENDING);
        assertThat(row.source).isEqualTo("form");
        assertThat(row.expiresAt).isEqualTo(NOW.plus(Duration.ofDays(7)));
        var event = lastEvent();
        assertThat(event.subscriberId()).isEqualTo(row.id);
        assertThat(event.email()).isEqualTo("ada@example.test");
        assertThat(event.link()).startsWith("https://beta.example.test/subscribe/confirm#token=");
        assertThat(token(event)).hasSize(43);
        assertThat(ConfirmToken.hash(token(event))).isEqualTo(row.tokenHash);
        assertThat(event.toString()).doesNotContain("ada@").doesNotContain(token(event));
    }

    @Test
    void request_pendingAddress_getsANewTokenAndTheEarlierStopsWorking() {
        ask("ada@example.test");
        var first = token(lastEvent());

        ask("ada@example.test");
        var second = token(lastEvent());

        verify(outbox, times(2)).publishSensitive(anyString(), anyString(), anyInt(), any());
        assertThat(second).isNotEqualTo(first);
        assertThatThrownBy(() -> confirm.confirmNewsletterSubscription(first))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(NotificationErrorCode.NEWSLETTER_TOKEN_INVALID));
        assertThat(confirm.confirmNewsletterSubscription(second)).isEqualTo("CONFIRMED");
    }

    @Test
    void request_confirmedAddress_publishesNothing() {
        ask("ada@example.test");
        confirm.confirmNewsletterSubscription(token(lastEvent()));

        ask("ada@example.test");

        verify(outbox, times(1)).publishSensitive(anyString(), anyString(), anyInt(), any());
        assertThat(store.row("ada@example.test").status).isEqualTo(SubscriberStatus.CONFIRMED);
    }

    @Test
    void request_unsubscribedAddress_becomesPendingAgain() {
        addresses.put(ADA, "ada@example.test");
        mine.setMyNewsletterSubscription(ADA, true);
        mine.setMyNewsletterSubscription(ADA, false);

        ask("ada@example.test");

        assertThat(store.row("ada@example.test").status).isEqualTo(SubscriberStatus.PENDING);
        verify(outbox).publishSensitive(anyString(), anyString(), anyInt(), any());
    }

    @Test
    void request_fourthWithinAnHour_isRateLimitedAndCountsTheHoneypotToo() {
        request.requestNewsletterSubscription(new RequestSubscription.Command("a@example.test", "bot", null), IP);
        ask("b@example.test");
        ask("c@example.test");

        assertThatThrownBy(() -> ask("d@example.test"))
                .isInstanceOfSatisfying(
                        RateLimitedException.class,
                        e -> assertThat(e.retryAfterSeconds()).isPositive());
        assertThat(store.rows).doesNotContainKey("d@example.test");

        request.requestNewsletterSubscription(
                new RequestSubscription.Command("e@example.test", null, null), "198.51.100.1");
        clock.now = NOW.plus(Duration.ofHours(1));
        ask("d@example.test");
        assertThat(store.rows).containsKey("d@example.test");
    }

    @Test
    void request_honeypotFilled_storesAndPublishesNothing() {
        request.requestNewsletterSubscription(
                new RequestSubscription.Command("ada@example.test", "https://spam.example", null), IP);

        assertThat(store.rows).isEmpty();
        verify(outbox, never()).publishSensitive(anyString(), anyString(), anyInt(), any());
        verify(captcha, never()).verify(any(), anyString());
    }

    @Test
    void request_captchaRefused_isCaptchaFailed() {
        when(captcha.verify(eq("bad"), anyString())).thenReturn(false);

        assertThatThrownBy(() -> request.requestNewsletterSubscription(
                        new RequestSubscription.Command("ada@example.test", null, "bad"), IP))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.CAPTCHA_FAILED));
        assertThat(store.rows).isEmpty();
    }

    @Test
    void request_notAnAddress_isValidationFailed() {
        assertThatThrownBy(() -> ask("not-an-address"))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
        assertThatThrownBy(() -> ask("a".repeat(250) + "@example.test")).isInstanceOf(BusinessException.class);
        assertThat(store.rows).isEmpty();
    }

    @Test
    void confirm_expiredUnknownOrOverlongToken_isTokenInvalid() {
        ask("ada@example.test");
        var token = token(lastEvent());
        clock.now = NOW.plus(Duration.ofDays(7));

        for (var raw : new String[] {token, "unknown", "", "x".repeat(200), null}) {
            assertThatThrownBy(() -> confirm.confirmNewsletterSubscription(raw))
                    .isInstanceOfSatisfying(
                            BusinessException.class,
                            e -> assertThat(e.errorCode()).isEqualTo(NotificationErrorCode.NEWSLETTER_TOKEN_INVALID));
        }
        assertThat(store.row("ada@example.test").status).isEqualTo(SubscriberStatus.PENDING);
    }

    @Test
    void confirm_twice_secondIsTokenInvalid() {
        ask("ada@example.test");
        var token = token(lastEvent());

        confirm.confirmNewsletterSubscription(token);

        assertThatThrownBy(() -> confirm.confirmNewsletterSubscription(token)).isInstanceOf(BusinessException.class);
        var row = store.row("ada@example.test");
        assertThat(row.confirmedAt).isEqualTo(NOW);
        assertThat(row.tokenHash).isNull();
    }

    @Test
    void member_subscribe_isConfirmedAtOnceIdempotentAndLinksAFormRow() {
        ask("ada@example.test");
        addresses.put(ADA, "Ada@Example.test");

        assertThat(mine.getMyNewsletterSubscription(ADA).subscribed()).isFalse();
        assertThat(mine.setMyNewsletterSubscription(ADA, true).subscribed()).isTrue();
        var version = store.row("ada@example.test").version;
        assertThat(mine.setMyNewsletterSubscription(ADA, true).subscribed()).isTrue();

        var row = store.row("ada@example.test");
        assertThat(store.rows).hasSize(1);
        assertThat(row.userId).isEqualTo(ADA);
        assertThat(row.status).isEqualTo(SubscriberStatus.CONFIRMED);
        assertThat(row.tokenHash).isNull();
        assertThat(row.version).isEqualTo(version);
        assertThat(mine.getMyNewsletterSubscription(ADA).subscribed()).isTrue();
    }

    @Test
    void member_newAddress_isInsertedWithSourceMember() {
        addresses.put(ADA, "ada@example.test");

        mine.setMyNewsletterSubscription(ADA, true);

        assertThat(store.row("ada@example.test").source).isEqualTo("member");
        verify(outbox, never()).publishSensitive(anyString(), anyString(), anyInt(), any());
    }

    @Test
    void member_withoutVerifiedAddress_cannotSubscribeButCanUnsubscribe() {
        assertThatThrownBy(() -> mine.setMyNewsletterSubscription(ADA, true))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(NotificationErrorCode.NEWSLETTER_EMAIL_UNVERIFIED));
        assertThat(mine.setMyNewsletterSubscription(ADA, false).subscribed()).isFalse();
        assertThat(mine.getMyNewsletterSubscription(ADA).subscribed()).isFalse();
    }

    @Test
    void member_unsubscribe_setsUnsubscribedAndIsIdempotent() {
        addresses.put(ADA, "ada@example.test");
        mine.setMyNewsletterSubscription(ADA, true);
        clock.now = NOW.plusSeconds(60);

        mine.setMyNewsletterSubscription(ADA, false);
        clock.now = NOW.plusSeconds(120);
        mine.setMyNewsletterSubscription(ADA, false);

        var row = store.row("ada@example.test");
        assertThat(row.status).isEqualTo(SubscriberStatus.UNSUBSCRIBED);
        assertThat(row.unsubscribedAt).isEqualTo(NOW.plusSeconds(60));
        assertThat(mine.getMyNewsletterSubscription(ADA).subscribed()).isFalse();
    }

    @Test
    void confirmedAfter_limitOutsideTheRange_isAProgrammingError() {
        assertThatThrownBy(() -> subscribers.confirmedAfter(null, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> subscribers.confirmedAfter(null, 1001)).isInstanceOf(IllegalArgumentException.class);
        assertThat(subscribers.confirmedAfter(null, 10)).isEmpty();
    }

    @Test
    void erasureAndExport_ownRowsOnly() {
        addresses.put(ADA, "ada@example.test");
        mine.setMyNewsletterSubscription(ADA, true);
        ask("bob@example.test");

        assertThat(new NewsletterExport(store).subscriptionsOf(ADA))
                .singleElement()
                .satisfies(s -> assertThat(s.status()).isEqualTo(SubscriberStatus.CONFIRMED))
                .satisfies(s -> assertThat(s.toString()).doesNotContain("ada@"));
        assertThat(new NewsletterErasure(store).eraseOf(ADA)).isEqualTo(1);
        assertThat(store.rows).containsOnlyKeys("bob@example.test");
    }
}
