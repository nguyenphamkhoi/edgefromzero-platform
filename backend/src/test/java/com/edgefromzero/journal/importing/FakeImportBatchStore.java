package com.edgefromzero.journal.importing;

import com.edgefromzero.journal.importing.application.ImportBatchStore;
import com.edgefromzero.journal.importing.application.ImportViews.ImportBatchView;
import com.edgefromzero.journal.importing.domain.ImportBatch;
import com.edgefromzero.journal.importing.domain.RowOutcome;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * An in-memory {@link ImportBatchStore} with the owner filter; the login hashes are kept per account, and every batch is
 * labelled with the account name {@code Main}.
 */
public class FakeImportBatchStore implements ImportBatchStore {

    private final Map<UUID, ImportBatch> rows = new LinkedHashMap<>();
    private final Map<UUID, String> hashes = new HashMap<>();
    public int locks;

    public void putHash(UUID accountId, String hash) {
        hashes.put(accountId, hash);
    }

    public String hashOf(UUID accountId) {
        return hashes.get(accountId);
    }

    @Override
    public String lockLoginHash(UUID userId, UUID accountId) {
        locks++;
        return hashes.get(accountId);
    }

    @Override
    public String loginHash(UUID userId, UUID accountId) {
        return hashes.get(accountId);
    }

    @Override
    public void storeLoginHash(UUID userId, UUID accountId, String hash) {
        hashes.putIfAbsent(accountId, hash);
    }

    @Override
    public void insert(ImportBatch batch, String actor) {
        rows.put(batch.id(), batch);
    }

    @Override
    public Optional<ImportBatch> findOwned(UUID userId, UUID id) {
        return Optional.ofNullable(rows.get(id)).filter(batch -> batch.userId().equals(userId));
    }

    @Override
    public Optional<ImportBatch> findOwnedForUpdate(UUID userId, UUID id) {
        return findOwned(userId, id);
    }

    @Override
    public void markUndone(ImportBatch batch, String actor) {
        rows.put(batch.id(), batch);
    }

    @Override
    public Optional<ImportBatchView> viewOf(UUID userId, UUID id) {
        return findOwned(userId, id).map(FakeImportBatchStore::view);
    }

    @Override
    public List<ImportBatchView> page(UUID userId, UUID accountId, int page, int size) {
        return mine(userId, accountId).stream()
                .skip((long) page * size)
                .limit(size)
                .map(FakeImportBatchStore::view)
                .toList();
    }

    @Override
    public long count(UUID userId, UUID accountId) {
        return mine(userId, accountId).size();
    }

    @Override
    public List<ImportBatch> allOf(UUID userId) {
        return mine(userId, null);
    }

    @Override
    public int deleteAllOf(UUID userId) {
        var mine = mine(userId, null);
        mine.forEach(batch -> rows.remove(batch.id()));
        return mine.size();
    }

    private List<ImportBatch> mine(UUID userId, UUID accountId) {
        return rows.values().stream()
                .filter(batch -> batch.userId().equals(userId))
                .filter(batch -> accountId == null || batch.accountId().equals(accountId))
                .sorted(Comparator.comparing(ImportBatch::createdAt).reversed())
                .toList();
    }

    private static ImportBatchView view(ImportBatch batch) {
        return new ImportBatchView(
                batch.id(),
                batch.accountId(),
                "Main",
                batch.format(),
                batch.fileName(),
                (int) batch.count(RowOutcome.CREATE),
                (int) batch.count(RowOutcome.UPDATE),
                (int) batch.count(RowOutcome.REFUSED),
                batch.createdAt(),
                batch.undoneAt());
    }
}
