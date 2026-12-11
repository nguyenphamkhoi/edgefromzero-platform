package com.edgefromzero.content.post.infrastructure;

import com.edgefromzero.content.post.application.ImageSweep;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Job {@code content.image-sweep} (ARCHITECTURE 11), weekly on Sunday at 04:30 UTC: deletes orphan Post images older than
 * 7 days in batches of 200 until a batch comes back short. The cron comes from {@code platform.content.image-sweep-cron};
 * {@code -} switches it off (tests).
 */
@Component
public class ImageSweepJob {

    private static final Logger LOG = LoggerFactory.getLogger(ImageSweepJob.class);
    /** A bound on one run (100 000 images); what is left waits for the next week. */
    private static final int MAX_BATCHES = 500;

    private final ImageSweep sweep;

    public ImageSweepJob(ImageSweep sweep) {
        this.sweep = sweep;
    }

    @Scheduled(cron = "${platform.content.image-sweep-cron:0 30 4 * * SUN}", zone = "UTC")
    @SchedulerLock(name = "content.image-sweep", lockAtMostFor = "PT30M", lockAtLeastFor = "PT10S")
    public void sweepOrphanImages() {
        var deleted = 0;
        for (int batch = 0; batch < MAX_BATCHES; batch++) {
            var count = sweep.sweepBatch();
            deleted += count;
            if (count < ImageSweep.BATCH) {
                break;
            }
        }
        if (deleted > 0) {
            LOG.info("Deleted {} orphan post images", deleted);
        }
    }
}
