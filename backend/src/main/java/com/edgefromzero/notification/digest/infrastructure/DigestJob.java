package com.edgefromzero.notification.digest.infrastructure;

import com.edgefromzero.notification.digest.application.Digests;
import com.edgefromzero.notification.digest.domain.DigestFrequency;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Job {@code notification.digests} (ARCHITECTURE 11, NTF-05): the daily run at 07:00 UTC and the weekly run on Monday
 * at 07:00 UTC, under one lock, so the two never overlap. The crons come from
 * {@code platform.notification.digests-daily-cron} and {@code -weekly-cron}; the value {@code -} switches one off (tests).
 */
@Component
public class DigestJob {

    private static final Logger LOG = LoggerFactory.getLogger(DigestJob.class);

    private final Digests digests;

    public DigestJob(Digests digests) {
        this.digests = digests;
    }

    @Scheduled(cron = "${platform.notification.digests-daily-cron:0 0 7 * * *}", zone = "UTC")
    @SchedulerLock(name = "notification.digests", lockAtMostFor = "PT2H", lockAtLeastFor = "PT1M")
    public void daily() {
        LOG.info("Queued {} daily digests", digests.run(DigestFrequency.DAILY));
    }

    @Scheduled(cron = "${platform.notification.digests-weekly-cron:0 0 7 * * MON}", zone = "UTC")
    @SchedulerLock(name = "notification.digests", lockAtMostFor = "PT2H", lockAtLeastFor = "PT1M")
    public void weekly() {
        LOG.info("Queued {} weekly digests", digests.run(DigestFrequency.WEEKLY));
    }
}
