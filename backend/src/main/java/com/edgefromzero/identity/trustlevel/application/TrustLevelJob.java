package com.edgefromzero.identity.trustlevel.application;

import com.edgefromzero.admin.facade.SiteSettingKeys;
import com.edgefromzero.admin.facade.SiteSettings;
import com.edgefromzero.identity.trustlevel.domain.TrustThresholds;
import java.util.UUID;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Job {@code identity.trust-levels} (IDN-15), nightly at 02:30 UTC; {@code platform.identity.trust-levels-cron}
 * {@code -} switches it off (tests). Reads the thresholds once per run, then walks the accounts in pages of 500 by id,
 * one transaction per page. Idempotent: a second run finds nothing to change. Logs counts only.
 */
@Component
public class TrustLevelJob {

    private static final Logger log = LoggerFactory.getLogger(TrustLevelJob.class);

    /** Accounts checked and accounts whose level changed in one run. */
    public record Summary(int checked, int changed) {}

    private final RecomputeTrustLevels recompute;
    private final SiteSettings settings;

    public TrustLevelJob(RecomputeTrustLevels recompute, SiteSettings settings) {
        this.recompute = recompute;
        this.settings = settings;
    }

    @Scheduled(cron = "${platform.identity.trust-levels-cron:0 30 2 * * *}", zone = "UTC")
    @SchedulerLock(name = "identity.trust-levels", lockAtMostFor = "PT2H", lockAtLeastFor = "PT5S")
    public void run() {
        var summary = execute();
        log.info("Trust levels recomputed: {} accounts checked, {} changed", summary.checked(), summary.changed());
    }

    public Summary execute() {
        var thresholds = thresholds();
        var checked = 0;
        var changed = 0;
        UUID after = null;
        while (true) {
            var page = recompute.recomputePage(after, thresholds);
            checked += page.checked();
            changed += page.changed();
            if (page.checked() < RecomputeTrustLevels.PAGE_SIZE) {
                return new Summary(checked, changed);
            }
            after = page.lastId();
        }
    }

    private TrustThresholds thresholds() {
        return new TrustThresholds(
                settings.get(SiteSettingKeys.TRUST_LEVEL1_READ_MINUTES),
                settings.get(SiteSettingKeys.TRUST_LEVEL1_REPLIES),
                settings.get(SiteSettingKeys.TRUST_LEVEL1_ACCOUNT_DAYS),
                settings.get(SiteSettingKeys.TRUST_LEVEL2_REPLIES),
                settings.get(SiteSettingKeys.TRUST_LEVEL2_ACCOUNT_DAYS),
                settings.get(SiteSettingKeys.TRUST_LEVEL2_MAX_UPHELD_REPORTS));
    }
}
