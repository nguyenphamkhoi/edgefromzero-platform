package com.edgefromzero.journal.mistake;

import com.edgefromzero.journal.mistake.application.ExportedMistake;
import com.edgefromzero.journal.mistake.application.MistakeStore;
import com.edgefromzero.journal.mistake.application.TradeMistakeStore;
import com.edgefromzero.journal.mistake.application.TradeMistakeView;
import com.edgefromzero.journal.mistake.domain.ChosenMistake;
import com.edgefromzero.journal.mistake.domain.Mistake;
import com.edgefromzero.journal.money.domain.Decimals;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * An in-memory {@link MistakeStore} and {@link TradeMistakeStore} with the database's owner filter, order (group, then
 * name case-insensitively), unique keys and merge arithmetic. Stored Mistakes are copies, so a change reaches the store
 * only through {@link #update}. Trades are registered with {@link #addTrade}.
 */
public class FakeMistakeStore implements MistakeStore, TradeMistakeStore {

    private record Row(UUID tradeId, UUID mistakeId, UUID userId, BigDecimal costR) {}

    private final Map<UUID, Mistake> mistakes = new LinkedHashMap<>();
    private final Map<UUID, UUID> trades = new LinkedHashMap<>();
    private final Map<String, Row> rows = new LinkedHashMap<>();

    public void addTrade(UUID userId, UUID tradeId) {
        trades.put(tradeId, userId);
    }

    /** The stored cost of the Mistake on the Trade (null when not estimated); see {@link #has} for presence. */
    public BigDecimal costOn(UUID tradeId, UUID mistakeId) {
        return rows.get(key(tradeId, mistakeId)).costR();
    }

    public boolean has(UUID tradeId, UUID mistakeId) {
        return rows.containsKey(key(tradeId, mistakeId));
    }

    private static String key(UUID tradeId, UUID mistakeId) {
        return tradeId + "/" + mistakeId;
    }

    private static Mistake copy(Mistake m) {
        return new Mistake(
                m.id(),
                m.userId(),
                m.details(),
                m.seedKey(),
                m.retired(),
                m.mergedIntoId(),
                m.createdAt(),
                m.updatedAt());
    }

    private static final Comparator<Mistake> ORDER = Comparator.comparing(
                    (Mistake m) -> m.details().group())
            .thenComparing(m -> m.details().name().toLowerCase(Locale.ROOT))
            .thenComparing(Mistake::id);

    private Stream<Mistake> of(UUID userId) {
        return mistakes.values().stream().filter(m -> m.userId().equals(userId)).sorted(ORDER);
    }

    @Override
    public List<Counted> listOf(UUID userId, boolean includeRetired) {
        return of(userId)
                .filter(m -> includeRetired || !m.retired())
                .map(m -> new Counted(copy(m), tradeCount(userId, m.id())))
                .toList();
    }

    @Override
    public long count(UUID userId) {
        return of(userId).count();
    }

    @Override
    public boolean anyDefault(UUID userId) {
        return of(userId).anyMatch(Mistake::isDefault);
    }

    @Override
    public int insertIfAbsent(List<Mistake> list, String actor) {
        var inserted = 0;
        for (var mistake : list) {
            var clash = of(mistake.userId())
                    .anyMatch(m -> Objects.equals(m.seedKey(), mistake.seedKey())
                            || sameName(m, mistake.details().name()));
            if (!clash) {
                mistakes.put(mistake.id(), copy(mistake));
                inserted++;
            }
        }
        return inserted;
    }

    @Override
    public Optional<Mistake> lock(UUID userId, UUID id) {
        return lockAll(userId, List.of(id)).stream().findFirst();
    }

    @Override
    public List<Mistake> lockAll(UUID userId, Collection<UUID> ids) {
        return new HashSet<>(ids)
                .stream()
                        .map(mistakes::get)
                        .filter(Objects::nonNull)
                        .filter(m -> m.userId().equals(userId))
                        .map(FakeMistakeStore::copy)
                        .toList();
    }

    @Override
    public List<Mistake> readShared(UUID userId, Collection<UUID> ids) {
        return lockAll(userId, ids);
    }

    @Override
    public long tradeCount(UUID userId, UUID id) {
        return rows.values().stream()
                .filter(r -> r.userId().equals(userId) && r.mistakeId().equals(id))
                .count();
    }

    private static boolean sameName(Mistake m, String name) {
        return m.details().name().equalsIgnoreCase(name);
    }

    @Override
    public boolean nameTaken(UUID userId, String name, UUID exceptId) {
        return of(userId).anyMatch(m -> sameName(m, name) && !m.id().equals(exceptId));
    }

    @Override
    public void insert(Mistake mistake, String actor) {
        mistakes.put(mistake.id(), copy(mistake));
    }

    @Override
    public void update(Mistake mistake, String actor) {
        if (mistakes.containsKey(mistake.id())) {
            mistakes.put(mistake.id(), copy(mistake));
        }
    }

    @Override
    public int moveTradeRows(UUID userId, UUID sourceId, UUID targetId) {
        var moved = 0;
        for (var row : List.copyOf(rows.values())) {
            if (!row.userId().equals(userId) || !row.mistakeId().equals(sourceId)) {
                continue;
            }
            rows.remove(key(row.tradeId(), sourceId));
            var target = rows.get(key(row.tradeId(), targetId));
            BigDecimal cost = row.costR();
            if (target != null && (target.costR() != null || cost != null)) {
                var sum = Objects.requireNonNullElse(target.costR(), BigDecimal.ZERO)
                        .add(Objects.requireNonNullElse(cost, BigDecimal.ZERO));
                cost = sum.min(BigDecimal.valueOf(100));
            } else if (target != null) {
                cost = null;
            }
            rows.put(key(row.tradeId(), targetId), new Row(row.tradeId(), targetId, userId, cost));
            moved++;
        }
        return moved;
    }

    @Override
    public List<ExportedMistake> exportOf(UUID userId) {
        return of(userId)
                .map(m -> new ExportedMistake(
                        m.id(),
                        m.details().group(),
                        m.details().name(),
                        m.isDefault(),
                        m.retired(),
                        m.mergedIntoId(),
                        m.createdAt(),
                        rows.values().stream()
                                .filter(r -> r.mistakeId().equals(m.id()))
                                .map(r -> new ExportedMistake.OnTrade(
                                        r.tradeId(), r.costR() == null ? null : Decimals.format(r.costR())))
                                .toList()))
                .toList();
    }

    @Override
    public int deleteAllOf(UUID userId) {
        rows.values().removeIf(r -> r.userId().equals(userId));
        var before = mistakes.size();
        mistakes.values().removeIf(m -> m.userId().equals(userId));
        return before - mistakes.size();
    }

    @Override
    public boolean lockTrade(UUID userId, UUID tradeId) {
        return tradeExists(userId, tradeId);
    }

    @Override
    public boolean tradeExists(UUID userId, UUID tradeId) {
        return userId.equals(trades.get(tradeId));
    }

    @Override
    public List<TradeMistakeView> ofTrade(UUID userId, UUID tradeId) {
        return rows.values().stream()
                .filter(r -> r.userId().equals(userId) && r.tradeId().equals(tradeId))
                .map(r -> mistakes.get(r.mistakeId()))
                .sorted(ORDER)
                .map(m -> {
                    var cost = rows.get(key(tradeId, m.id())).costR();
                    return new TradeMistakeView(
                            m.id(),
                            m.details().group(),
                            m.details().name(),
                            cost == null ? null : Decimals.format(cost),
                            m.retired());
                })
                .toList();
    }

    @Override
    public Set<UUID> mistakeIdsOf(UUID userId, UUID tradeId) {
        var ids = new HashSet<UUID>();
        rows.values().stream()
                .filter(r -> r.userId().equals(userId) && r.tradeId().equals(tradeId))
                .forEach(r -> ids.add(r.mistakeId()));
        return ids;
    }

    @Override
    public void replace(UUID userId, UUID tradeId, List<ChosenMistake> choices, Instant now) {
        rows.values().removeIf(r -> r.userId().equals(userId) && r.tradeId().equals(tradeId));
        for (var choice : choices) {
            rows.put(key(tradeId, choice.mistakeId()), new Row(tradeId, choice.mistakeId(), userId, choice.costR()));
        }
    }
}
