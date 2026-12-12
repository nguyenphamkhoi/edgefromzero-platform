package com.edgefromzero.notification.inapp.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.notification.FakeMemberContacts;
import com.edgefromzero.notification.inapp.FakeNotificationStore;
import com.edgefromzero.notification.inapp.application.Notifications;
import com.edgefromzero.notification.inapp.domain.NotificationType;
import com.edgefromzero.notification.preference.FakePreferenceStore;
import com.edgefromzero.notification.preference.application.ChannelDecision;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** JRN-13 slice B2: {@code notification.rule-alert} with in-memory stores. */
class RuleAlertSubscriberTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

    private final ObjectMapper mapper = new ObjectMapper();
    private final FakeNotificationStore store = new FakeNotificationStore();
    // No address is asked for: RULE_ALERT is in-app only (Phase 2 plan decision 10).
    private final Notifications notifications = new Notifications(
            store,
            new ChannelDecision(new FakePreferenceStore()),
            FakeMemberContacts.of(ids -> Map.of()),
            null,
            Clock.fixed(NOW, ZoneOffset.UTC),
            "https://beta.example.test");
    private final RuleAlertSubscriber subscriber = new RuleAlertSubscriber(notifications, mapper);

    private final UUID ada = UUID.randomUUID();
    private final UUID trade = UUID.randomUUID();

    private EventEnvelope event(UUID userId, String rule, Integer limit) {
        var payload = mapper.createObjectNode()
                .put("alertId", UUID.randomUUID().toString())
                .put("userId", userId == null ? null : userId.toString())
                .put("tradeId", trade.toString())
                .put("rule", rule)
                .put("futureField", "ignored");
        if (limit != null) {
            payload.put("limit", limit);
        }
        return new EventEnvelope(UUID.randomUUID(), "journal.rule.breached", 1, NOW, "journal", payload);
    }

    @Test
    void onRuleBreached_afterLoss_notifiesTheOwnerWithTheFixedTitleAndTheTradeLink() {
        var event = event(ada, "AFTER_LOSS", 30);

        subscriber.onRuleBreached(event);

        assertThat(store.rows).singleElement().satisfies(row -> {
            assertThat(row.userId).isEqualTo(ada);
            assertThat(row.type).isEqualTo(NotificationType.RULE_ALERT);
            assertThat(row.title).isEqualTo("Rule alert: a trade within 30 minutes after a loss");
            assertThat(row.link).isEqualTo("/journal/trades/" + trade);
            assertThat(row.sourceEventId).isEqualTo(event.eventId());
        });
    }

    @Test
    void onRuleBreached_maxPerDay_hasTheDailyTitle() {
        subscriber.onRuleBreached(event(ada, "MAX_PER_DAY", 3));

        assertThat(store.rows)
                .singleElement()
                .satisfies(row -> assertThat(row.title).isEqualTo("Rule alert: more than 3 trades today"));
    }

    @Test
    void onRuleBreached_sameEventTwice_writesOneNotification() {
        var event = event(ada, "AFTER_LOSS", 30);

        subscriber.onRuleBreached(event);
        subscriber.onRuleBreached(event);

        assertThat(store.rows).hasSize(1);
    }

    @Test
    void onRuleBreached_payloadWithoutMemberRuleOrLimit_isRefused() {
        assertThatThrownBy(() -> subscriber.onRuleBreached(event(null, "AFTER_LOSS", 30)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> subscriber.onRuleBreached(event(ada, null, 30)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> subscriber.onRuleBreached(event(ada, "AFTER_LOSS", null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> subscriber.onRuleBreached(event(ada, "LATE", 30)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> subscriber.onRuleBreached(event(ada, "AFTER_LOSS", 0)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(store.rows).isEmpty();
    }
}
