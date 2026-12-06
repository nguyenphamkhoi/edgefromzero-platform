package com.edgefromzero.notification.email.infrastructure;

import com.edgefromzero.notification.email.application.DeliveryCleanup;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Job {@code notification.delivery-cleanup} (ARCHITECTURE 11), daily at 03:45 UTC; the cron comes from
 * {@code platform.notification.delivery-cleanup-cron}, the value {@code -} switches it off (tests).
 */
@Component
public class DeliveryCleanupJob {

    private static final Logger LOG = LoggerFactory.getLogger(DeliveryCleanupJob.class);

    private final DeliveryCleanup cleanup;

    public DeliveryCleanupJob(DeliveryCleanup cleanup) {
        this.cleanup = cleanup;
    }

    @Scheduled(cron = "${platform.notification.delivery-cleanup-cron:0 45 3 * * *}", zone = "UTC")
    @SchedulerLock(name = "notification.delivery-cleanup", lockAtMostFor = "PT30M", lockAtLeastFor = "PT1M")
    public void cleanUp() {
        LOG.info("Deleted {} sent email deliveries older than 90 days", cleanup.cleanup());
    }
}
