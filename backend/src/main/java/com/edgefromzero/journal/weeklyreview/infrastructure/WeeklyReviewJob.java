package com.edgefromzero.journal.weeklyreview.infrastructure;

import com.edgefromzero.journal.weeklyreview.application.DueWeeklyReviews;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Job {@code journal.weekly-review} (ARCHITECTURE 11, JRN-11, Phase 3 plan decision 25): hourly, creates the previous
 * ISO week's Weekly review of each Member whose local time has passed Monday 06:00 ({@link DueWeeklyReviews}). The cron
 * comes from {@code platform.journal.weekly-review-cron}; {@code -} switches it off (tests).
 */
@Component
public class WeeklyReviewJob {

    private static final Logger LOG = LoggerFactory.getLogger(WeeklyReviewJob.class);

    private final DueWeeklyReviews due;

    public WeeklyReviewJob(DueWeeklyReviews due) {
        this.due = due;
    }

    @Scheduled(cron = "${platform.journal.weekly-review-cron:0 7 * * * *}", zone = "UTC")
    @SchedulerLock(name = "journal.weekly-review", lockAtMostFor = "PT50M", lockAtLeastFor = "PT1M")
    public void createDueWeeklyReviews() {
        var created = due.run();
        if (created > 0) {
            LOG.info("Created {} weekly reviews", created);
        }
    }
}
