package com.edgefromzero.admin.auditlog.application;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Job {@code admin.audit-retention}, daily at 04:15 UTC; the cron {@code -} switches it off (tests). */
@Component
public class AuditRetentionJob {

    private static final Logger log = LoggerFactory.getLogger(AuditRetentionJob.class);

    private final AuditRetention retention;

    public AuditRetentionJob(AuditRetention retention) {
        this.retention = retention;
    }

    @Scheduled(cron = "${platform.admin.audit-retention-cron:0 15 4 * * *}", zone = "UTC")
    @SchedulerLock(name = "admin.audit-retention", lockAtMostFor = "PT30M", lockAtLeastFor = "PT1M")
    public void purge() {
        var deleted = retention.purge();
        if (deleted > 0) {
            log.info("Deleted {} audit-log row(s) past retention", deleted);
        }
    }
}
