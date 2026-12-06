package com.edgefromzero.identity.signingkey.application;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Job {@code identity.signing-key-retire}, hourly: {@code RETIRING} keys past {@code retire_after} become {@code RETIRED}. */
@Component
public class SigningKeyRetireJob {

    private static final Logger log = LoggerFactory.getLogger(SigningKeyRetireJob.class);

    private final SigningKeys keys;

    public SigningKeyRetireJob(SigningKeys keys) {
        this.keys = keys;
    }

    @Scheduled(cron = "${platform.identity.signing-key-retire-cron:0 0 * * * *}", zone = "UTC")
    @SchedulerLock(name = "identity.signing-key-retire", lockAtMostFor = "PT10M", lockAtLeastFor = "PT1M")
    public void retire() {
        var retired = keys.retireExpired();
        if (retired > 0) {
            log.info("Retired {} signing key(s)", retired);
        }
    }
}
