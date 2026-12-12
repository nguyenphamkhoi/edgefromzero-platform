package com.edgefromzero.journal.weeklyreview;

import com.edgefromzero.journal.weeklyreview.application.ExportedWeeklyReview;
import com.edgefromzero.journal.weeklyreview.application.TradeLink;
import com.edgefromzero.journal.weeklyreview.application.WeeklyReviewStore;
import com.edgefromzero.journal.weeklyreview.application.WeeklyReviewSummary;
import com.edgefromzero.journal.weeklyreview.domain.IsoWeek;
import com.edgefromzero.journal.weeklyreview.domain.WeekSnapshot;
import com.edgefromzero.journal.weeklyreview.domain.WeeklyReview;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * An in-memory {@link WeeklyReviewStore}. A review is kept as the aggregate (copied on read through its fields); the
 * week's Trades are set by the test ({@link #trades}, one entry per owner with their entry times), and so are the
 * links ({@link #links}).
 */
public class FakeWeeklyReviewStore implements WeeklyReviewStore {

    /** One Closed trade of an owner with its entry time. */
    public record Entered(UUID userId, Instant openedAt, WeekSnapshot.WeekTrade trade) {}

    public final Map<String, WeeklyReview> reviews = new LinkedHashMap<>();
    public final List<Entered> trades = new ArrayList<>();
    public final Map<UUID, TradeLink> links = new HashMap<>();

    private static String key(UUID userId, IsoWeek week) {
        return userId + "/" + week;
    }

    private static WeeklyReview copy(WeeklyReview r) {
        return new WeeklyReview(
                r.id(),
                r.userId(),
                r.week(),
                r.weekStart(),
                r.weekEnd(),
                r.snapshot(),
                r.notes(),
                r.completedAt(),
                r.createdAt(),
                r.updatedAt(),
                r.version());
    }

    private List<WeeklyReview> of(UUID userId) {
        return reviews.values().stream()
                .filter(r -> r.userId().equals(userId))
                .sorted(Comparator.comparing(WeeklyReview::week).reversed())
                .toList();
    }

    @Override
    public Optional<WeeklyReview> findOwned(UUID userId, IsoWeek week) {
        return Optional.ofNullable(reviews.get(key(userId, week))).map(FakeWeeklyReviewStore::copy);
    }

    @Override
    public boolean exists(UUID userId, IsoWeek week) {
        return reviews.containsKey(key(userId, week));
    }

    @Override
    public List<WeeklyReviewSummary> pageOf(UUID userId, int page, int size) {
        return of(userId).stream()
                .skip((long) page * size)
                .limit(size)
                .map(r -> new WeeklyReviewSummary(
                        r.week().toString(),
                        r.snapshot().figures().tradeCount(),
                        r.snapshot().figures().totalR(),
                        r.completed(),
                        r.createdAt()))
                .toList();
    }

    @Override
    public long count(UUID userId) {
        return of(userId).size();
    }

    @Override
    public boolean insert(WeeklyReview review, String actor) {
        return reviews.putIfAbsent(key(review.userId(), review.week()), copy(review)) == null;
    }

    @Override
    public boolean update(WeeklyReview review, long expectedVersion, String actor) {
        var key = key(review.userId(), review.week());
        var stored = reviews.get(key);
        if (stored == null || stored.version() != expectedVersion) {
            return false;
        }
        var next = copy(review);
        next.stored();
        reviews.put(key, next);
        return true;
    }

    @Override
    public List<WeekSnapshot.WeekTrade> closedTradesBetween(UUID userId, Instant from, Instant to) {
        return trades.stream()
                .filter(e -> e.userId().equals(userId)
                        && !e.openedAt().isBefore(from)
                        && e.openedAt().isBefore(to))
                .map(Entered::trade)
                .toList();
    }

    @Override
    public Map<UUID, TradeLink> tradeLinks(UUID userId, Set<UUID> tradeIds) {
        var found = new HashMap<UUID, TradeLink>();
        tradeIds.forEach(id -> {
            if (links.containsKey(id)) {
                found.put(id, links.get(id));
            }
        });
        return found;
    }

    @Override
    public List<UUID> membersWithClosedTrades(Instant from, Instant to, UUID after, int limit) {
        return trades.stream()
                .filter(e -> !e.openedAt().isBefore(from) && e.openedAt().isBefore(to))
                .map(Entered::userId)
                .distinct()
                .sorted()
                .filter(id -> after == null || id.compareTo(after) > 0)
                .limit(limit)
                .toList();
    }

    @Override
    public List<ExportedWeeklyReview> findAllOf(UUID userId) {
        return of(userId).stream()
                .map(r -> new ExportedWeeklyReview(
                        r.id(),
                        r.week().toString(),
                        r.weekStart(),
                        r.weekEnd(),
                        r.snapshot().figures(),
                        r.snapshot().topMistakes(),
                        r.snapshot().bestTradeId(),
                        r.snapshot().worstTradeId(),
                        r.notes().notes(),
                        r.notes().focusNextWeek(),
                        r.completedAt(),
                        r.createdAt(),
                        r.updatedAt()))
                .toList();
    }

    @Override
    public int deleteAllOf(UUID userId) {
        var keys = reviews.entrySet().stream()
                .filter(e -> e.getValue().userId().equals(userId))
                .map(Map.Entry::getKey)
                .toList();
        keys.forEach(reviews::remove);
        return keys.size();
    }
}
