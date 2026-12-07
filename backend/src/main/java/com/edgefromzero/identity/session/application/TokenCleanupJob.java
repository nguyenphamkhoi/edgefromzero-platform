package com.edgefromzero.identity.session.application;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Job {@code identity.token-cleanup}, hourly; {@code platform.identity.token-cleanup-cron} {@code -} switches it off (tests). */
@Component
public class TokenCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(TokenCleanupJob.class);

    private final TokenCleanup cleanup;

    public TokenCleanupJob(TokenCleanup cleanup) {
        this.cleanup = cleanup;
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
    }
}
