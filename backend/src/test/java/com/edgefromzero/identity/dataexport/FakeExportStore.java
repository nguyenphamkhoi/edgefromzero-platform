package com.edgefromzero.identity.dataexport;

import com.edgefromzero.identity.dataexport.application.ExportStore;
import com.edgefromzero.identity.dataexport.domain.DataExport;
import com.edgefromzero.identity.dataexport.domain.ExportStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** In-memory store with the rules of the SQL of the JDBC adapter (a boundary of the unit tests). */
public final class FakeExportStore implements ExportStore {

    public final List<DataExport> rows = new ArrayList<>();
    public final Set<UUID> liveAccounts = new HashSet<>();
    public final Map<UUID, Recipient> recipients = new HashMap<>();
    public final Map<String, Grant> grants = new HashMap<>();

    @Override
    public boolean lockLiveAccount(UUID userId) {
        return liveAccounts.contains(userId);
    }

    @Override
    public Optional<Instant> lastCountedRequestAt(UUID userId) {
        return rows.stream()
                .filter(r -> r.userId().equals(userId) && r.status() != ExportStatus.FAILED)
                .map(DataExport::requestedAt)
                .max(Comparator.naturalOrder());
    }

    @Override
    public void insertRequested(UUID id, UUID userId, Instant now) {
        rows.add(new DataExport(id, userId, ExportStatus.REQUESTED, null, now, null, null));
    }

    @Override
    public List<DataExport> newest(UUID userId, int limit) {
        return rows.stream()
                .filter(r -> r.userId().equals(userId))
                .sorted(Comparator.comparing(DataExport::requestedAt).reversed())
                .limit(limit)
                .toList();
    }

    @Override
    public Optional<Claimed> claimNextRequested() {
        return rows.stream()
                .filter(r -> r.status() == ExportStatus.REQUESTED)
                .min(Comparator.comparing(DataExport::requestedAt))
                .map(r -> new Claimed(r.id(), r.userId()));
    }

    @Override
    public Optional<Recipient> findRecipient(UUID userId) {
        return Optional.ofNullable(recipients.get(userId));
    }

    @Override
    public boolean markReady(UUID id, String fileKey, Instant readyAt, Instant expiresAt) {
        return replace(
                id,
                ExportStatus.REQUESTED,
                r -> new DataExport(
                        r.id(), r.userId(), ExportStatus.READY, fileKey, r.requestedAt(), readyAt, expiresAt));
    }

    @Override
    public void markFailed(UUID id, Instant now) {
        replace(id, ExportStatus.REQUESTED, r -> with(r, ExportStatus.FAILED, r.fileKey(), r.expiresAt()));
    }

    @Override
    public Optional<Grant> consumeDownloadToken(String tokenHash, Instant now) {
        return Optional.ofNullable(grants.remove(tokenHash));
    }

    @Override
    public Optional<DataExport> findReady(UUID exportId, UUID userId, Instant now) {
        return rows.stream()
                .filter(r -> r.id().equals(exportId)
                        && r.userId().equals(userId)
                        && r.status() == ExportStatus.READY
                        && r.expiresAt().isAfter(now))
                .findFirst();
    }

    @Override
    public void expireNow(UUID exportId, Instant now) {
        replace(exportId, ExportStatus.READY, r -> with(r, ExportStatus.EXPIRED, r.fileKey(), now));
    }

    @Override
    public boolean markDownloadFailed(UUID exportId, Instant now) {
        return replace(exportId, ExportStatus.EXPIRED, r -> with(r, ExportStatus.FAILED, r.fileKey(), r.expiresAt()));
    }

    @Override
    public int expireDue(Instant now) {
        var due = rows.stream()
                .filter(r -> r.status() == ExportStatus.READY && !r.expiresAt().isAfter(now))
                .map(DataExport::id)
                .toList();
        due.forEach(
                id -> replace(id, ExportStatus.READY, r -> with(r, ExportStatus.EXPIRED, r.fileKey(), r.expiresAt())));
        return due.size();
    }

    @Override
    public List<DataExport> withFilesToDelete(int limit, Instant expiredBy) {
        return rows.stream()
                .filter(r -> (r.status() == ExportStatus.EXPIRED || r.status() == ExportStatus.FAILED)
                        && r.fileKey() != null
                        && !r.expiresAt().isAfter(expiredBy))
                .limit(limit)
                .toList();
    }

    @Override
    public void clearFileKey(UUID exportId, Instant now) {
        for (var i = 0; i < rows.size(); i++) {
            var r = rows.get(i);
            if (r.id().equals(exportId)) {
                rows.set(i, with(r, r.status(), null, r.expiresAt()));
            }
        }
    }

    public DataExport row(UUID id) {
        return rows.stream().filter(r -> r.id().equals(id)).findFirst().orElseThrow();
    }

    private static DataExport with(DataExport r, ExportStatus status, String fileKey, Instant expiresAt) {
        return new DataExport(r.id(), r.userId(), status, fileKey, r.requestedAt(), r.readyAt(), expiresAt);
    }

    private boolean replace(UUID id, ExportStatus from, java.util.function.UnaryOperator<DataExport> change) {
        for (var i = 0; i < rows.size(); i++) {
            var r = rows.get(i);
            if (r.id().equals(id) && r.status() == from) {
                rows.set(i, change.apply(r));
                return true;
            }
        }
        return false;
    }
}
