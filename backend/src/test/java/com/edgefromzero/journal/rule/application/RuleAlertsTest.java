package com.edgefromzero.journal.rule.application;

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

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.identity.facade.MemberTimeZones;
import com.edgefromzero.journal.rule.FakeRuleAlertStore;
import com.edgefromzero.journal.rule.domain.Rule;
import com.edgefromzero.journal.rule.domain.RuleCheck;
import com.edgefromzero.journal.settings.FakeJournalSettingsStore;
import com.edgefromzero.journal.settings.domain.JournalSettings;
import com.edgefromzero.journal.trade.application.TradeEntered;
import com.edgefromzero.journal.trade.application.TradeFilter;
import com.edgefromzero.journal.trade.domain.Direction;
import com.edgefromzero.journal.trade.domain.TradeSource;
import com.edgefromzero.journal.trade.domain.TradeStatus;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** JRN-13's application rules with in-memory stores: flags, alerts, the 24-hour rule of the event, the list's checks. */
class RuleAlertsTest {

    private static final Instant NOW = Instant.parse("2026-12-10T12:00:00Z");

    private final FakeRuleAlertStore store = new FakeRuleAlertStore();
    private final FakeJournalSettingsStore settings = new FakeJournalSettingsStore();
    private final OutboxPublisher outbox = mock(OutboxPublisher.class);
    private final HashMap<UUID, ZoneId> zoneRows = new HashMap<>();
    private final List<Set<UUID>> zoneCalls = new java.util.ArrayList<>();
    private final MemberTimeZones zones = ids -> {
        zoneCalls.add(ids);
        var result = new HashMap<UUID, ZoneId>();
        ids.forEach(id -> result.put(id, zoneRows.getOrDefault(id, ZoneOffset.UTC)));
        return result;
    };
    private final RuleAlerts alerts = new RuleAlerts(store, settings, zones, outbox, Clock.fixed(NOW, ZoneOffset.UTC));
    private final MyRuleAlerts mine = new MyRuleAlerts(store);
    private final UUID ada = UUID.randomUUID();

    private TradeEntered entered(Instant openedAt, TradeSource source) {
        return new TradeEntered(ada, UUID.randomUUID(), openedAt, source);
    }

    private void lossClosedAt(Instant closedAt) {
        store.others.add(new RuleCheck.OtherTrade(
                UUID.randomUUID(), closedAt.minus(Duration.ofHours(1)), closedAt, new BigDecimal("-10")));
    }

    @Test
    void entered_recentEntryAfterALoss_writesTheAlertAndTheEvent() {
        lossClosedAt(NOW.minus(Duration.ofMinutes(20)));
        var entry = entered(NOW.minus(Duration.ofMinutes(5)), TradeSource.MANUAL);

        alerts.entered(entry);

        assertThat(store.rows).singleElement().satisfies(row -> {
            assertThat(row.rule()).isEqualTo(Rule.AFTER_LOSS);
            assertThat(row.limit()).isEqualTo(30);
            assertThat(row.tradeId()).isEqualTo(entry.tradeId());
            assertThat(row.createdAt()).isEqualTo(NOW);
        });
        var row = store.rows.get(0);
        verify(outbox)
                .publish(
                        "journal",
                        "journal.rule.breached",
                        1,
                        new RuleBreached(row.id(), ada, entry.tradeId(), "AFTER_LOSS", 30));
    }

    @Test
    void entered_entryOlderThan24Hours_isFlaggedSilently() {
        var openedAt = NOW.minus(Duration.ofDays(3));
        lossClosedAt(openedAt.minus(Duration.ofMinutes(1)));

        alerts.entered(entered(openedAt, TradeSource.IMPORT));

        assertThat(store.rows).hasSize(1);
        verify(outbox, never()).publish(anyString(), anyString(), anyInt(), any());
    }

    @Test
    void entered_exactly24HoursOld_isSilent() {
        var openedAt = NOW.minus(Duration.ofHours(24));
        lossClosedAt(openedAt.minus(Duration.ofMinutes(1)));

        alerts.entered(entered(openedAt, TradeSource.IMPORT));

        assertThat(store.rows).hasSize(1);
        verify(outbox, never()).publish(anyString(), anyString(), anyInt(), any());
    }

    @Test
    void entered_bothRulesOff_readsNothing() {
        settings.rows.put(ada, new JournalSettings(false, 0, 0));
        lossClosedAt(NOW.minus(Duration.ofMinutes(1)));

        alerts.entered(entered(NOW, TradeSource.MANUAL));

        assertThat(store.rows).isEmpty();
        assertThat(store.windows).isEmpty();
        assertThat(zoneCalls).isEmpty();
    }

    @Test
    void entered_dailyLimitInTheMembersZone_usesTheZoneOfTheFacade() {
        zoneRows.put(ada, ZoneId.of("Asia/Ho_Chi_Minh"));
        settings.rows.put(ada, new JournalSettings(false, 0, 1));
        // 16:30 UTC on 9 December is 23:30 in Hanoi; the entry at 17:30 UTC is on 10 December there.
        store.others.add(
                new RuleCheck.OtherTrade(UUID.randomUUID(), Instant.parse("2026-12-09T16:30:00Z"), null, null));

        alerts.entered(entered(Instant.parse("2026-12-09T17:30:00Z"), TradeSource.MANUAL));

        assertThat(store.rows).isEmpty();
        assertThat(zoneCalls).containsExactly(Set.of(ada));
        assertThat(store.windows.get(0).dayFrom()).isEqualTo(Instant.parse("2026-12-09T17:00:00Z"));
    }

    @Test
    void entered_alertAlreadyWritten_publishesNothingMore() {
        lossClosedAt(NOW.minus(Duration.ofMinutes(20)));
        var entry = entered(NOW.minus(Duration.ofMinutes(5)), TradeSource.MANUAL);
        store.insert(UUID.randomUUID(), ada, entry.tradeId(), Rule.AFTER_LOSS, 30, NOW);

        alerts.entered(entry);

        assertThat(store.rows).hasSize(1);
        verify(outbox, never()).publish(anyString(), anyString(), anyInt(), any());
    }

    @Test
    void entered_bothRules_writesTwoAlertsAndTwoEvents() {
        settings.rows.put(ada, new JournalSettings(false, 60, 1));
        lossClosedAt(NOW.minus(Duration.ofMinutes(10)));

        alerts.entered(entered(NOW, TradeSource.MANUAL));

        assertThat(store.rows)
                .extracting(FakeRuleAlertStore.Row::rule)
                .containsExactly(Rule.AFTER_LOSS, Rule.MAX_PER_DAY);
        verify(outbox, times(2)).publish(eq("journal"), eq("journal.rule.breached"), eq(1), any(RuleBreached.class));
    }

    // --- MyRuleAlerts

    @Test
    void listMyRuleAlerts_ruleChosen_answersThatRulesAlertsAndTotal() {
        store.views.add(view(Rule.AFTER_LOSS));
        store.views.add(view(Rule.MAX_PER_DAY));

        var page = mine.listMyRuleAlerts(ada, TradeFilter.ALL, "MAX_PER_DAY", 0, 20);

        assertThat(page.items()).extracting(RuleAlertView::rule).containsExactly(Rule.MAX_PER_DAY);
        assertThat(page.total()).isEqualTo(1);
        assertThat(mine.listMyRuleAlerts(ada, TradeFilter.ALL, null, 0, 20).total())
                .isEqualTo(2);
    }

    @Test
    void listMyRuleAlerts_unknownRuleOrPageOutOfRange_isValidationFailed() {
        for (var call : List.<Runnable>of(
                () -> mine.listMyRuleAlerts(ada, TradeFilter.ALL, "LATE", 0, 20),
                () -> mine.listMyRuleAlerts(ada, TradeFilter.ALL, null, -1, 20),
                () -> mine.listMyRuleAlerts(ada, TradeFilter.ALL, null, 0, 0),
                () -> mine.listMyRuleAlerts(ada, TradeFilter.ALL, null, 0, 101))) {
            assertThatThrownBy(call::run)
                    .isInstanceOfSatisfying(
                            BusinessException.class,
                            e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
        }
    }

    @Test
    void summariseMyRuleAlerts_oneRuleWithAlerts_answersBothRulesInOrder() {
        store.summaries.add(new RuleAlertSummary(Rule.MAX_PER_DAY, 2, 1, 1, 0, "1.5", "20", "USD"));

        var summary = mine.summariseMyRuleAlerts(ada, TradeFilter.ALL);

        assertThat(summary)
                .containsExactly(
                        RuleAlertSummary.none(Rule.AFTER_LOSS),
                        new RuleAlertSummary(Rule.MAX_PER_DAY, 2, 1, 1, 0, "1.5", "20", "USD"));
    }

    private static RuleAlertView view(Rule rule) {
        return new RuleAlertView(
                UUID.randomUUID(),
                rule,
                3,
                NOW,
                new RuleAlertView.AlertedTrade(
                        UUID.randomUUID(), "XAUUSD", Direction.LONG, NOW, TradeStatus.OPEN, null, "USD", null));
    }
}
