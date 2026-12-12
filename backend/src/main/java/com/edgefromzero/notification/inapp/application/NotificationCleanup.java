package com.edgefromzero.notification.inapp.application;

import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Component;

/**
 * Deletes Notifications older than 180 days (job {@code notification.notification-cleanup}), in batches of
 * {@value #BATCH}, each its own short statement; a second run finds nothing more.
 */
@Component
public class NotificationCleanup {

    static final Duration RETENTION = Duration.ofDays(180);
    static final int BATCH = 1000;

    private final NotificationStore store;
    private final Clock clock;

    public NotificationCleanup(NotificationStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    /** Returns how many rows were deleted. */
    public long cleanup() {
        var cutoff = clock.instant().minus(RETENTION);
        long total = 0;
        int deleted;
        do {
            deleted = store.deleteOlderThan(cutoff, BATCH);
            total += deleted;
        } while (deleted == BATCH);
        return total;
    }
}
