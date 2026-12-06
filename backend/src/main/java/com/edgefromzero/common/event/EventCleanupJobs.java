package com.edgefromzero.common.event;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The {@code <module>.event-cleanup} job of each schema (ARCHITECTURE 11), daily at 03:30 UTC. The cron comes from
 * {@code platform.events.cleanup-cron}; the value {@code -} switches the jobs off (tests).
 */
@Component
public class EventCleanupJobs {

    private static final String CRON = "${platform.events.cleanup-cron:0 30 3 * * *}";
    private static final String LOCK_AT_MOST = "PT30M";
    private static final String LOCK_AT_LEAST = "PT1M";

    private final EventCleanup cleanup;

    public EventCleanupJobs(EventCleanup cleanup) {
        this.cleanup = cleanup;
    }

    @Scheduled(cron = CRON, zone = "UTC")
    @SchedulerLock(name = "identity.event-cleanup", lockAtMostFor = LOCK_AT_MOST, lockAtLeastFor = LOCK_AT_LEAST)
    public void identity() {
        cleanup.cleanup("identity");
    }

    @Scheduled(cron = CRON, zone = "UTC")
    @SchedulerLock(name = "content.event-cleanup", lockAtMostFor = LOCK_AT_MOST, lockAtLeastFor = LOCK_AT_LEAST)
    public void content() {
        cleanup.cleanup("content");
    }

    @Scheduled(cron = CRON, zone = "UTC")
    @SchedulerLock(name = "forum.event-cleanup", lockAtMostFor = LOCK_AT_MOST, lockAtLeastFor = LOCK_AT_LEAST)
    public void forum() {
        cleanup.cleanup("forum");
    }

    @Scheduled(cron = CRON, zone = "UTC")
    @SchedulerLock(name = "journal.event-cleanup", lockAtMostFor = LOCK_AT_MOST, lockAtLeastFor = LOCK_AT_LEAST)
    public void journal() {
        cleanup.cleanup("journal");
    }

    @Scheduled(cron = CRON, zone = "UTC")
    @SchedulerLock(name = "notification.event-cleanup", lockAtMostFor = LOCK_AT_MOST, lockAtLeastFor = LOCK_AT_LEAST)
    public void notification() {
        cleanup.cleanup("notification");
    }

    @Scheduled(cron = CRON, zone = "UTC")
    @SchedulerLock(name = "admin.event-cleanup", lockAtMostFor = LOCK_AT_MOST, lockAtLeastFor = LOCK_AT_LEAST)
    public void admin() {
        cleanup.cleanup("admin");
    }
}
