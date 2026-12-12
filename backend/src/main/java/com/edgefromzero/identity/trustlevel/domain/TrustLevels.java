package com.edgefromzero.identity.trustlevel.domain;

/**
 * The trust level rules of ADR 0012: 0 new, 1 basic, 2 member (computed every night), 3 regular (set only by an
 * Administrator, always locked).
 */
public final class TrustLevels {

    public static final int MAX_LEVEL = 3;
    /** The highest level the nightly job computes. */
    public static final int MAX_COMPUTED = 2;

    private TrustLevels() {}

    /**
     * The highest level of 0, 1 and 2 whose conditions the activity meets. {@code accountDays} counts whole days since
     * the account was created.
     */
    public static int computed(
            TrustThresholds thresholds, int readMinutes, long replies, long upheldReports, long accountDays) {
        var basic = readMinutes >= thresholds.level1ReadMinutes()
                && replies >= thresholds.level1Replies()
                && accountDays >= thresholds.level1AccountDays();
        if (!basic) {
            return 0;
        }
        var member = replies >= thresholds.level2Replies()
                && accountDays >= thresholds.level2AccountDays()
                && upheldReports <= thresholds.level2MaxUpheldReports();
        return member ? MAX_COMPUTED : 1;
    }

    /** The setting an Administrator's override stores: level 3 is always locked. */
    public static Setting override(int level, boolean locked) {
        if (level < 0 || level > MAX_LEVEL) {
            throw new IllegalArgumentException("Trust level must be 0 to " + MAX_LEVEL + ": " + level);
        }
        return new Setting(level, level == MAX_LEVEL || locked);
    }

    /** A stored trust level and whether the nightly job leaves it alone. */
    public record Setting(int level, boolean locked) {}
}
