package com.edgefromzero.identity.session.application;

import com.edgefromzero.identity.dataexport.application.ExportCleanup;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Job {@code identity.token-cleanup}, hourly; {@code platform.identity.token-cleanup-cron} {@code -} switches it off
 * (tests). It also expires data exports and deletes their ZIPs (IDN-12).
 */
@Component
public class TokenCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(TokenCleanupJob.class);

    private final TokenCleanup cleanup;
    private final ExportCleanup exportCleanup;

    public TokenCleanupJob(TokenCleanup cleanup, ExportCleanup exportCleanup) {
        this.cleanup = cleanup;
        this.exportCleanup = exportCleanup;
    }

    @Scheduled(cron = "${platform.identity.token-cleanup-cron:0 15 * * * *}", zone = "UTC")
    @SchedulerLock(name = "identity.token-cleanup", lockAtMostFor = "PT30M", lockAtLeastFor = "PT1M")
    public void cleanUp() {
        var deleted = cleanup.cleanUp();
        log.info(
                "Token clean-up removed {} refresh tokens, {} one-time tokens, {} attempt counters, {} sessions",
                deleted.refreshTokens(),
                deleted.oneTimeTokens(),
                deleted.attemptCounters(),
                deleted.sessions());
        var exports = exportCleanup.cleanUp();
        log.info("Export clean-up expired {} exports and deleted {} files", exports.expired(), exports.files());
    }
}
