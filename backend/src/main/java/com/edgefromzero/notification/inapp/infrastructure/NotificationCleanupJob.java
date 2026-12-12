package com.edgefromzero.notification.inapp.infrastructure;

import com.edgefromzero.notification.inapp.application.NotificationCleanup;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Job {@code notification.notification-cleanup} (ARCHITECTURE 11), daily at 03:50 UTC; the cron comes from
 * {@code platform.notification.notification-cleanup-cron}, the value {@code -} switches it off (tests).
 */
@Component
public class NotificationCleanupJob {

    private static final Logger LOG = LoggerFactory.getLogger(NotificationCleanupJob.class);

    private final NotificationCleanup cleanup;

    public NotificationCleanupJob(NotificationCleanup cleanup) {
        this.cleanup = cleanup;
    }

    @Scheduled(cron = "${platform.notification.notification-cleanup-cron:0 50 3 * * *}", zone = "UTC")
    @SchedulerLock(name = "notification.notification-cleanup", lockAtMostFor = "PT30M", lockAtLeastFor = "PT1M")
    public void cleanUp() {
        LOG.info("Deleted {} notifications older than 180 days", cleanup.cleanup());
    }
}
