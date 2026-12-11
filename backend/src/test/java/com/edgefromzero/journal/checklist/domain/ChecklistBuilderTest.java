package com.edgefromzero.journal.checklist.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.journal.checklist.domain.ChecklistItem.Source;
import com.edgefromzero.journal.checklist.domain.ClosedTrade.UsedMistake;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ChecklistBuilderTest {

    private static final Instant T0 = Instant.parse("2026-11-01T08:00:00Z");

    private static final UsedMistake MOVED_STOP = mistake("Moved the stop");
    private static final UsedMistake CHASED = mistake("Chased the entry");
    private static final UsedMistake REVENGE = mistake("Revenge trade");
    private static final UsedMistake NEWS = mistake("Ignored the news");
    private static final UsedMistake OVERSIZED = mistake("Oversized");

    private static UsedMistake mistake(String name) {
        return new UsedMistake(UUID.randomUUID(), name);
    }

    private static ClosedTrade trade(int hour, UsedMistake... mistakes) {
        return new ClosedTrade(UUID.randomUUID(), T0.plus(Duration.ofHours(hour)), List.of(mistakes));
    }

    /**
     * 32 Closed trades, trade {@code i} closed at hour {@code i} (31 the latest). In the latest 30 (hours 2–31): Moved the
     * stop on 8, Revenge trade on 6 (last at hour 21), Chased the entry on 6 (last at hour 15, twice on one trade),
     * Oversized on 5, Ignored the news on 1. Over all 32 trades Oversized would have 7 and Ignored the news 3.
     */
    private static List<ClosedTrade> thirtyTwoClosedTrades() {
        var trades = new ArrayList<ClosedTrade>();
        for (var hour = 0; hour < 32; hour++) {
            var mistakes = new ArrayList<UsedMistake>();
            if (hour < 2) {
                mistakes.add(OVERSIZED);
                mistakes.add(NEWS);
            }
            if (hour >= 2 && hour <= 9) {
                mistakes.add(MOVED_STOP);
            }
            if (hour >= 10 && hour <= 15) {
                mistakes.add(CHASED);
            }
            if (hour == 10) {
                mistakes.add(CHASED);
            }
            if (hour >= 16 && hour <= 21) {
                mistakes.add(REVENGE);
            }
            if (hour == 22) {
                mistakes.add(NEWS);
            }
            if (hour >= 23 && hour <= 27) {
                mistakes.add(OVERSIZED);
            }
            trades.add(trade(hour, mistakes.toArray(UsedMistake[]::new)));
        }
        Collections.shuffle(trades, new Random(12));
        return trades;
    }

    @Test
    void build_thirtyTwoClosedTrades_countsTheLatestThirty_onceEachTrade_tiesByLatestUse() {
        var setupId = UUID.randomUUID();

        var items = ChecklistBuilder.build(setupId, List.of("Trend on H4", "Liquidity taken"), thirtyTwoClosedTrades());

        assertThat(items)
                .containsExactly(
                        new ChecklistItem("rule:" + setupId + ":1", "Trend on H4", Source.SETUP_RULE),
                        new ChecklistItem("rule:" + setupId + ":2", "Liquidity taken", Source.SETUP_RULE),
                        new ChecklistItem(
                                "avoid:" + MOVED_STOP.mistakeId(), "Avoid: Moved the stop", Source.AVOID_MISTAKE),
                        new ChecklistItem("avoid:" + REVENGE.mistakeId(), "Avoid: Revenge trade", Source.AVOID_MISTAKE),
                        new ChecklistItem(
                                "avoid:" + CHASED.mistakeId(), "Avoid: Chased the entry", Source.AVOID_MISTAKE));
    }

    @Test
    void build_withoutSetup_givesOnlyTheAvoidItems() {
        var items = ChecklistBuilder.build(null, List.of(), thirtyTwoClosedTrades());

        assertThat(items).hasSize(3).allMatch(item -> item.source() == Source.AVOID_MISTAKE);
    }

    @Test
    void build_noClosedTrade_givesOnlyTheRules() {
        var setupId = UUID.randomUUID();

        assertThat(ChecklistBuilder.build(setupId, List.of("Trend on H4"), List.of()))
                .extracting(ChecklistItem::itemKey)
                .containsExactly("rule:" + setupId + ":1");
        assertThat(ChecklistBuilder.build(null, List.of(), List.of())).isEmpty();
    }

    @Test
    void build_fewerThanThreeMistakes_givesFewerItems_andTradesWithoutMistakesCountNothing() {
        var items = ChecklistBuilder.build(null, List.of(), List.of(trade(1, NEWS), trade(2), trade(3, NEWS)));

        assertThat(items).extracting(ChecklistItem::text).containsExactly("Avoid: Ignored the news");
    }

    @Test
    void build_sameCountAndSameLatestUse_ordersByNameIgnoringCase() {
        var zebra = mistake("zebra");
        var apple = mistake("Apple");
        var banana = mistake("banana");
        var cherry = mistake("Cherry");

        var items = ChecklistBuilder.build(null, List.of(), List.of(trade(5, zebra, cherry, banana, apple)));

        assertThat(items)
                .extracting(ChecklistItem::text)
                .containsExactly("Avoid: Apple", "Avoid: banana", "Avoid: Cherry");
    }

    @Test
    void build_tradesBeyondTheLatestThirty_areNotCounted() {
        var trades = new ArrayList<ClosedTrade>();
        trades.add(trade(0, OVERSIZED));
        for (var hour = 1; hour <= 30; hour++) {
            trades.add(trade(hour));
        }

        assertThat(ChecklistBuilder.build(null, List.of(), trades)).isEmpty();
    }
}
