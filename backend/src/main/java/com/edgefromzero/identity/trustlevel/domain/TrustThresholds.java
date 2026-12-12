package com.edgefromzero.identity.trustlevel.domain;

/**
 * The thresholds of trust levels 1 and 2 (ADR 0012), read from the site settings at the start of each run. Level 2
 * also needs every condition of level 1.
 */
public record TrustThresholds(
        int level1ReadMinutes,
        int level1Replies,
        int level1AccountDays,
        int level2Replies,
        int level2AccountDays,
        int level2MaxUpheldReports) {

    /** ADR 0012's values: read 30 minutes, 5 replies, 2 days; 20 replies, 10 days, no upheld report. */
    public static final TrustThresholds DEFAULTS = new TrustThresholds(30, 5, 2, 20, 10, 0);
}
