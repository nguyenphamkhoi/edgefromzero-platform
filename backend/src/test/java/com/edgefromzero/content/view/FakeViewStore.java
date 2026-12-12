package com.edgefromzero.content.view;

import com.edgefromzero.content.view.application.ViewStore;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/** {@link ViewStore} in memory, with the same arithmetic as the JDBC adapter. */
public class FakeViewStore implements ViewStore {

    public record Raw(UUID postId, LocalDate day, String visitorHash) {}

    public record Daily(UUID postId, LocalDate day) {}

    public final Map<String, UUID> publishedSlugs = new HashMap<>();
    public final Map<LocalDate, byte[]> salts = new TreeMap<>();
    public final Set<Raw> raw = new HashSet<>();
    public final Map<Daily, Long> daily = new HashMap<>();
    public final Map<String, Long> postsByStatus = new HashMap<>();
    /** Set to make {@link #saltOf} answer empty, as after a concurrent roll-up. */
    public boolean saltGone;

    public int totalsCalls;

    @Override
    public Optional<UUID> findPublishedPostId(String slug) {
        return Optional.ofNullable(publishedSlugs.get(slug));
    }

    @Override
    public Optional<byte[]> saltOf(LocalDate day, byte[] candidate) {
        if (saltGone) {
            return Optional.empty();
        }
        return Optional.of(salts.computeIfAbsent(day, d -> candidate.clone()));
    }

    @Override
    public void recordView(UUID postId, LocalDate day, String visitorHash) {
        raw.add(new Raw(postId, day, visitorHash));
    }

    @Override
    public int rollUpBefore(LocalDate today, int batch) {
        List<Raw> picked = new ArrayList<>();
        for (var row : raw) {
            if (picked.size() < batch && row.day().isBefore(today)) {
                picked.add(row);
            }
        }
        for (var row : picked) {
            raw.remove(row);
            daily.merge(new Daily(row.postId(), row.day()), 1L, Long::sum);
        }
        return picked.size();
    }

    @Override
    public int deleteSaltsBefore(LocalDate today) {
        var before = salts.size();
        salts.keySet().removeIf(day -> day.isBefore(today));
        return before - salts.size();
    }

    @Override
    public Map<UUID, Long> totalsOf(Collection<UUID> postIds) {
        totalsCalls++;
        var totals = new HashMap<UUID, Long>();
        daily.forEach((key, views) -> {
            if (postIds.contains(key.postId())) {
                totals.merge(key.postId(), views, Long::sum);
            }
        });
        raw.stream()
                .filter(row -> postIds.contains(row.postId()))
                .forEach(row -> totals.merge(row.postId(), 1L, Long::sum));
        return totals;
    }

    @Override
    public long viewsBetween(LocalDate from, LocalDate to) {
        var total = 0L;
        for (var entry : daily.entrySet()) {
            var day = entry.getKey().day();
            if (!day.isBefore(from) && !day.isAfter(to)) {
                total += entry.getValue();
            }
        }
        return total
                + raw.stream()
                        .filter(row -> !row.day().isBefore(from) && !row.day().isAfter(to))
                        .count();
    }

    @Override
    public Map<String, Long> countPostsByStatus() {
        return Map.copyOf(postsByStatus);
    }
}
