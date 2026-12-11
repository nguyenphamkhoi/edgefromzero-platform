package com.edgefromzero.journal.checklist.domain;

import com.edgefromzero.journal.checklist.domain.ChecklistItem.Source;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Builds the Pre-trade checklist (JRN-12): the chosen Setup's Rules in their order, then "Avoid: <Mistake>" for the
 * Member's three most frequent Mistakes of their latest 30 Closed trades (by {@code closedAt}, over every account). A
 * Mistake counts once per Trade; ties go to the most recent use, then the name (case ignored). Fewer Mistakes give
 * fewer items; no Closed trade gives none.
 */
public final class ChecklistBuilder {

    /** How many of the latest Closed trades are counted. */
    public static final int RECENT_TRADES = 30;

    /** How many "avoid" items the checklist holds at most. */
    public static final int AVOID_ITEMS = 3;

    static final String AVOID_PREFIX = "Avoid: ";

    private static final Comparator<ClosedTrade> LATEST_FIRST = Comparator.comparing(ClosedTrade::closedAt)
            .thenComparing(trade -> trade.tradeId().toString())
            .reversed();

    private ChecklistBuilder() {}

    /**
     * The items for {@code setupId}'s {@code rules} (none without a Setup: {@code setupId} null) and the Member's
     * {@code closedTrades}; more than {@link #RECENT_TRADES} trades are cut to the latest.
     */
    public static List<ChecklistItem> build(UUID setupId, List<String> rules, List<ClosedTrade> closedTrades) {
        var items = new ArrayList<ChecklistItem>();
        if (setupId != null) {
            for (var i = 0; i < rules.size(); i++) {
                items.add(new ChecklistItem("rule:" + setupId + ":" + (i + 1), rules.get(i), Source.SETUP_RULE));
            }
        }
        for (var mistake : mostFrequent(closedTrades)) {
            items.add(new ChecklistItem(
                    "avoid:" + mistake.mistakeId(), AVOID_PREFIX + mistake.name(), Source.AVOID_MISTAKE));
        }
        return List.copyOf(items);
    }

    /** At most {@link #AVOID_ITEMS} Mistakes of the latest {@link #RECENT_TRADES} trades, most frequent first. */
    static List<ClosedTrade.UsedMistake> mostFrequent(List<ClosedTrade> closedTrades) {
        var tally = new LinkedHashMap<UUID, Tally>();
        closedTrades.stream().sorted(LATEST_FIRST).limit(RECENT_TRADES).forEach(trade -> count(tally, trade));
        return tally.values().stream()
                .sorted(Comparator.comparingInt(Tally::trades)
                        .reversed()
                        .thenComparing(Tally::lastUsed, Comparator.reverseOrder())
                        .thenComparing(t -> t.mistake().name().toLowerCase(Locale.ROOT))
                        .thenComparing(t -> t.mistake().name())
                        .thenComparing(t -> t.mistake().mistakeId().toString()))
                .limit(AVOID_ITEMS)
                .map(Tally::mistake)
                .toList();
    }

    private static void count(Map<UUID, Tally> tally, ClosedTrade trade) {
        var seen = new HashSet<UUID>();
        for (var mistake : trade.mistakes()) {
            if (seen.add(mistake.mistakeId())) {
                tally.merge(
                        mistake.mistakeId(),
                        new Tally(mistake, 1, trade.closedAt()),
                        (a, b) -> new Tally(
                                a.mistake(),
                                a.trades() + 1,
                                a.lastUsed().isAfter(b.lastUsed()) ? a.lastUsed() : b.lastUsed()));
            }
        }
    }

    private record Tally(ClosedTrade.UsedMistake mistake, int trades, Instant lastUsed) {}
}
