package com.edgefromzero.admin.sitesettings.domain;

import com.edgefromzero.admin.facade.SettingKey;
import com.edgefromzero.admin.facade.SiteSettingKeys;
import java.util.OptionalInt;
import java.util.Set;

/**
 * The rules over several keys (ADM-05): a level 2 trust threshold is not below the level 1 threshold of the same measure,
 * and a level's forum limit is not below the limit of the level under it (no limit counts as the highest).
 */
public final class SettingRules {

    private SettingRules() {}

    /**
     * Throws {@link SettingRejectedException} for the first broken rule. Of the two keys of a broken pair, it names the
     * one the save changed ({@code changed}); the higher one when the save changed both or neither.
     */
    public static void check(SettingValues values, Set<String> changed) {
        atLeast(values, changed, SiteSettingKeys.TRUST_LEVEL1_REPLIES, SiteSettingKeys.TRUST_LEVEL2_REPLIES);
        atLeast(values, changed, SiteSettingKeys.TRUST_LEVEL1_ACCOUNT_DAYS, SiteSettingKeys.TRUST_LEVEL2_ACCOUNT_DAYS);
        for (var level = 1; level <= SiteSettingKeys.MAX_LEVEL; level++) {
            notLower(values, changed, SiteSettingKeys.threadsPerDay(level - 1), SiteSettingKeys.threadsPerDay(level));
            notLower(values, changed, SiteSettingKeys.repliesPerDay(level - 1), SiteSettingKeys.repliesPerDay(level));
            notLower(values, changed, SiteSettingKeys.linksPerPost(level - 1), SiteSettingKeys.linksPerPost(level));
        }
    }

    private static void atLeast(
            SettingValues values, Set<String> changed, SettingKey<Integer> lower, SettingKey<Integer> higher) {
        if (values.get(higher) < values.get(lower)) {
            throw broken(changed, lower, higher);
        }
    }

    private static void notLower(
            SettingValues values, Set<String> changed, SettingKey<OptionalInt> lower, SettingKey<OptionalInt> higher) {
        var below = values.get(lower);
        var above = values.get(higher);
        if (above.isPresent() && (below.isEmpty() || above.getAsInt() < below.getAsInt())) {
            throw broken(changed, lower, higher);
        }
    }

    private static SettingRejectedException broken(Set<String> changed, SettingKey<?> lower, SettingKey<?> higher) {
        if (changed.contains(lower.name()) && !changed.contains(higher.name())) {
            return new SettingRejectedException(
                    lower.name(), lower.name() + " may not be above " + higher.name() + ".");
        }
        return new SettingRejectedException(higher.name(), higher.name() + " may not be below " + lower.name() + ".");
    }
}
