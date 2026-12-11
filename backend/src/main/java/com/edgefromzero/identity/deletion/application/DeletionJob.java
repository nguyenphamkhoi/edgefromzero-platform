package com.edgefromzero.identity.deletion.application;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Job {@code identity.deletions}, hourly; {@code platform.identity.deletions-cron} {@code -} switches it off (tests). */
@Component
public class DeletionJob {

    static final int MAX_PER_RUN = 50;

    private final ExecuteDeletion deletions;

    public DeletionJob(ExecuteDeletion deletions) {
        this.deletions = deletions;
    }

    @Scheduled(cron = "${platform.identity.deletions-cron:0 0 * * * *}", zone = "UTC")
    @SchedulerLock(name = "identity.deletions", lockAtMostFor = "PT30M", lockAtLeastFor = "PT5S")
    public void run() {
        execute();
    }

    /** Deletes up to 50 due accounts, each in its own transaction; returns how many were deleted. */
    public int execute() {
        var done = 0;
        while (done < MAX_PER_RUN && deletions.deleteNext()) {
            done++;
        }
        return done;
    }
}
