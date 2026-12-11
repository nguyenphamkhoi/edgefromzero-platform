package com.edgefromzero.identity.dataexport.application;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Job {@code identity.exports}, every minute; {@code platform.identity.exports-cron} {@code -} switches it off (tests). */
@Component
public class ExportJob {

    static final int MAX_PER_RUN = 5;

    private final BuildExport builder;

    public ExportJob(BuildExport builder) {
        this.builder = builder;
    }

    @Scheduled(cron = "${platform.identity.exports-cron:0 * * * * *}", zone = "UTC")
    @SchedulerLock(name = "identity.exports", lockAtMostFor = "PT30M", lockAtLeastFor = "PT5S")
    public void run() {
        build();
    }

    /** Builds up to five requested exports, one at a time; returns how many were taken. */
    int build() {
        var taken = 0;
        while (taken < MAX_PER_RUN && builder.buildNext()) {
            taken++;
        }
        return taken;
    }
}
