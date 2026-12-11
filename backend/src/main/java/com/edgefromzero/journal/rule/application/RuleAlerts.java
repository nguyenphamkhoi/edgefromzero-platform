package com.edgefromzero.journal.rule.application;

import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.identity.facade.MemberTimeZones;
import com.edgefromzero.journal.rule.domain.RuleCheck;
import com.edgefromzero.journal.settings.application.JournalSettingsStore;
import com.edgefromzero.journal.trade.application.TradeEntered;
import com.edgefromzero.journal.trade.application.TradeEntryHook;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * JRN-13: the rule check of every new entry (Phase 3 plan decision 26), run by the trade entry and the import through
 * {@link TradeEntryHook} in the entry's transaction. Each broken rule adds its name to the Trade's {@code rule_flags} and
 * writes a {@code rule_alerts} row with the limit of the owner's settings; {@code journal.rule.breached} goes to the
 * outbox only when the entry is less than 24 hours old by the {@link Clock}, so an old imported Trade is flagged
 * silently. The Member's calendar day comes from {@code identity.facade.MemberTimeZones} (decision 12). A later edit
 * does not check again.
 */
@Component
public class RuleAlerts implements TradeEntryHook {

    static final Duration RECENT = Duration.ofHours(24);

    private final RuleAlertStore store;
    private final JournalSettingsStore settings;
    private final MemberTimeZones zones;
    private final OutboxPublisher outbox;
    private final Clock clock;

    public RuleAlerts(
            RuleAlertStore store,
            JournalSettingsStore settings,
            MemberTimeZones zones,
            OutboxPublisher outbox,
            Clock clock) {
        this.store = store;
        this.settings = settings;
        this.zones = zones;
        this.outbox = outbox;
        this.clock = clock;
    }

    @Override
    public void entered(TradeEntered entered) {
        var limits = settings.of(entered.userId());
        if (limits.minutesAfterLoss() == 0 && limits.maxTradesPerDay() == 0) {
            return;
        }
        var zone = limits.maxTradesPerDay() == 0
                ? ZoneOffset.UTC
                : zones.of(Set.of(entered.userId())).getOrDefault(entered.userId(), ZoneOffset.UTC);
        var check = new RuleCheck(limits.minutesAfterLoss(), limits.maxTradesPerDay(), zone);
        var entry = new RuleCheck.Entry(entered.tradeId(), entered.openedAt());
        var others = store.othersAround(
                entered.userId(), entered.tradeId(), entered.openedAt(), check.window(entry.openedAt()));
        var now = clock.instant();
        var recent = entered.openedAt().isAfter(now.minus(RECENT));
        for (var breach : check.check(entry, others)) {
            var id = Ids.newId();
            var written = store.insert(id, entered.userId(), entered.tradeId(), breach.rule(), breach.limit(), now);
            if (written && recent) {
                outbox.publish(
                        "journal",
                        RuleBreached.TYPE,
                        RuleBreached.VERSION,
                        new RuleBreached(
                                id,
                                entered.userId(),
                                entered.tradeId(),
                                breach.rule().name(),
                                breach.limit()));
            }
        }
    }
}
