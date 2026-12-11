package com.edgefromzero.content.view.infrastructure;

import com.edgefromzero.content.view.application.ViewRollup;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Job {@code content.view-rollup} (ARCHITECTURE 11), hourly at five past: moves raw View rows of earlier days into the
 * daily totals in batches of 10 000 until a batch comes back short, then deletes the salts of earlier days. The cron
 * comes from {@code platform.content.view-rollup-cron}; {@code -} switches it off (tests).
 */
@Component
public class ViewRollupJob {

    private static final Logger LOG = LoggerFactory.getLogger(ViewRollupJob.class);
    /** A bound on one run (10 million raw rows); what is left waits for the next hour. */
    private static final int MAX_BATCHES = 1000;

    private final ViewRollup rollup;

    public ViewRollupJob(ViewRollup rollup) {
        this.rollup = rollup;
    }

    @Scheduled(cron = "${platform.content.view-rollup-cron:0 5 * * * *}", zone = "UTC")
    @SchedulerLock(name = "content.view-rollup", lockAtMostFor = "PT30M", lockAtLeastFor = "PT10S")
    public void rollUpViews() {
        var moved = 0L;
        for (int batch = 0; batch < MAX_BATCHES; batch++) {
            var count = rollup.rollUpBatch();
            moved += count;
            if (count < ViewRollup.BATCH) {
                break;
            }
        }
        var salts = rollup.deletePastSalts();
        if (moved > 0 || salts > 0) {
            LOG.info("Rolled up {} raw post views and deleted {} past salts", moved, salts);
        }
    }
}
