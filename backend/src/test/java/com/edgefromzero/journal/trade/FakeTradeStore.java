package com.edgefromzero.journal.trade;

import com.edgefromzero.journal.trade.application.TradeFilter;
import com.edgefromzero.journal.trade.application.TradeListItem;
import com.edgefromzero.journal.trade.application.TradeStore;
import com.edgefromzero.journal.trade.application.TradeView;
import com.edgefromzero.journal.trade.domain.Trade;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * An in-memory {@link TradeStore} with the owner filter and the version check; the list answers every Trade of the owner
 * (the filter's SQL is tested against PostgreSQL), and every Trade is labelled with the same names.
 */
public class FakeTradeStore implements TradeStore {

    public static final TradeView.Labels LABELS = new TradeView.Labels("Main", "USD", "XAUUSD", null);

    private final Map<UUID, Trade> rows = new LinkedHashMap<>();
    private final Map<UUID, Long> versions = new LinkedHashMap<>();

    @Override
    public Optional<Trade> findOwned(UUID userId, UUID id) {
        return Optional.ofNullable(rows.get(id)).filter(trade -> trade.userId().equals(userId));
    }

    @Override
    public Optional<TradeView.Labels> labelsOf(UUID userId, UUID id) {
        return findOwned(userId, id).map(trade -> LABELS);
    }

    @Override
    public List<TradeListItem> pageOf(UUID userId, TradeFilter filter, int page, int size) {
        return of(userId).stream()
                .skip((long) page * size)
                .limit(size)
                .map(trade -> new TradeListItem(
                        trade.id(),
                        trade.terms().accountId(),
                        LABELS.accountName(),
                        trade.terms().instrumentId(),
                        LABELS.symbol(),
                        trade.terms().direction(),
                        trade.status(),
                        trade.execution() == null ? null : trade.execution().openedAt(),
                        trade.closedAt(),
                        trade.createdAt(),
                        null,
                        null,
                        LABELS.currency(),
                        null,
                        trade.terms().setupId(),
                        null,
                        trade.terms().tags(),
                        false,
                        trade.ruleFlags()))
                .toList();
    }

    @Override
    public long count(UUID userId, TradeFilter filter) {
        return of(userId).size();
    }

    @Override
    public void insert(Trade trade, String actor) {
        rows.put(trade.id(), trade);
        versions.put(trade.id(), trade.version());
    }

    @Override
    public boolean update(Trade trade, long expectedVersion, String actor) {
        var stored = versions.get(trade.id());
        if (stored == null
                || stored != expectedVersion
                || !rows.get(trade.id()).userId().equals(trade.userId())) {
            return false;
        }
        rows.put(trade.id(), trade);
        versions.put(trade.id(), expectedVersion + 1);
        return true;
    }

    @Override
    public boolean delete(UUID userId, UUID id) {
        if (findOwned(userId, id).isEmpty()) {
            return false;
        }
        rows.remove(id);
        versions.remove(id);
        return true;
    }

    @Override
    public Map<String, Trade> findByPositions(UUID userId, UUID accountId, Collection<String> positionIds) {
        var found = new HashMap<String, Trade>();
        for (var trade : of(userId)) {
            if (trade.terms().accountId().equals(accountId) && positionIds.contains(trade.externalPositionId())) {
                found.put(trade.externalPositionId(), trade);
            }
        }
        return found;
    }

    @Override
    public List<UUID> idsImportedBy(UUID userId, UUID importBatchId) {
        return of(userId).stream()
                .filter(trade -> importBatchId.equals(trade.importBatchId()))
                .map(Trade::id)
                .toList();
    }

    @Override
    public List<UUID> deleteImportedBy(UUID userId, UUID importBatchId) {
        var ids = idsImportedBy(userId, importBatchId);
        ids.forEach(id -> delete(userId, id));
        return ids;
    }

    /** The stored version of a Trade (the fake raises it on each update). */
    public long versionOf(UUID id) {
        return versions.get(id);
    }

    @Override
    public List<Trade> findAllOf(UUID userId) {
        return of(userId);
    }

    @Override
    public int deleteAllOf(UUID userId) {
        var mine = of(userId);
        mine.forEach(trade -> delete(userId, trade.id()));
        return mine.size();
    }

    private List<Trade> of(UUID userId) {
        return rows.values().stream()
                .filter(trade -> trade.userId().equals(userId))
                .toList();
    }
}
