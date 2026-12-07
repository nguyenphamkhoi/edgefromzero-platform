package com.edgefromzero.admin.auditlog.application;

import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Deletes audit rows older than the retention (two years, {@code platform.admin.audit-retention}), in batches. */
@Service
public class AuditRetention {

    static final int BATCH = 1000;

    private final AuditLogStore store;
    private final Clock clock;
    private final Duration retention;

    public AuditRetention(
            AuditLogStore store, Clock clock, @Value("${platform.admin.audit-retention:P730D}") Duration retention) {
        this.store = store;
        this.clock = clock;
        this.retention = retention;
    }

    /** Returns how many rows were deleted. */
    public long purge() {
        var cutoff = clock.instant().minus(retention);
        long total = 0;
        int deleted;
        do {
            deleted = store.deleteOlderThan(cutoff, BATCH);
            total += deleted;
        } while (deleted == BATCH);
        return total;
    }
}
