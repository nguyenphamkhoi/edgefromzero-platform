package com.edgefromzero.admin.auditlog.application;

import com.edgefromzero.admin.auditlog.domain.AuditRecord;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Port of the {@code admin.audit_log} table. */
public interface AuditLogStore {

    /** Inserts the row; a row with the same {@code eventId} already there makes it a no-op. */
    void insertIfAbsent(AuditRecord record);

    List<AuditRecord> find(Filter filter, int page, int size);

    long count(Filter filter);

    /** Deletes at most {@code batch} rows older than {@code cutoff}; returns how many. */
    int deleteOlderThan(Instant cutoff, int batch);

    record Filter(UUID actorId, String action, String targetType, String targetId, Instant from, Instant to) {}
}
