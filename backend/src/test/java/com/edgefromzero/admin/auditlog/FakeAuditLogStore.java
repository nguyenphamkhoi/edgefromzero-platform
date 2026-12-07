package com.edgefromzero.admin.auditlog;

import com.edgefromzero.admin.auditlog.application.AuditLogStore;
import com.edgefromzero.admin.auditlog.domain.AuditRecord;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** In-memory {@link AuditLogStore} for unit and web-slice tests. */
public class FakeAuditLogStore implements AuditLogStore {

    public final List<AuditRecord> rows = new ArrayList<>();

    @Override
    public void insertIfAbsent(AuditRecord record) {
        if (rows.stream().noneMatch(r -> r.eventId().equals(record.eventId()))) {
            rows.add(record);
        }
    }

    private List<AuditRecord> matching(Filter f) {
        return rows.stream()
                .filter(r -> f.actorId() == null || f.actorId().equals(r.actorId()))
                .filter(r -> f.action() == null || f.action().equals(r.action()))
                .filter(r -> f.targetType() == null || f.targetType().equals(r.targetType()))
                .filter(r -> f.targetId() == null || f.targetId().equals(r.targetId()))
                .filter(r -> f.from() == null || !r.occurredAt().isBefore(f.from()))
                .filter(r -> f.to() == null || !r.occurredAt().isAfter(f.to()))
                .sorted(Comparator.comparing(AuditRecord::occurredAt).reversed())
                .toList();
    }

    @Override
    public List<AuditRecord> find(Filter filter, int page, int size) {
        return matching(filter).stream().skip((long) page * size).limit(size).toList();
    }

    @Override
    public long count(Filter filter) {
        return matching(filter).size();
    }

    @Override
    public int deleteOlderThan(Instant cutoff, int batch) {
        var old = rows.stream()
                .filter(r -> r.occurredAt().isBefore(cutoff))
                .limit(batch)
                .toList();
        rows.removeAll(old);
        return old.size();
    }
}
