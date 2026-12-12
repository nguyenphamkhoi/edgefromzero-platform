package com.edgefromzero.admin.sitesettings.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.admin.facade.SiteSettingKeys;
import java.util.OptionalInt;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SettingRulesTest {

    private static void assertBroken(SettingValues values, Set<String> changed, String key, String message) {
        assertThatThrownBy(() -> SettingRules.check(values, changed))
                .isInstanceOfSatisfying(SettingRejectedException.class, e -> {
                    assertThat(e.key()).isEqualTo(key);
                    assertThat(e.getMessage()).contains(message);
                });
    }

    @Test
    void check_defaults_holdEveryRule() {
        assertThatCode(() -> SettingRules.check(SettingValues.defaults(), Set.of()))
                .doesNotThrowAnyException();
    }

    @Test
    void check_level2RepliesBelowLevel1_namesLevel2() {
        var values = SettingValues.defaults().with(SiteSettingKeys.TRUST_LEVEL2_REPLIES, 4);

        assertBroken(
                values,
                Set.of(SiteSettingKeys.TRUST_LEVEL2_REPLIES.name()),
                "trust.level2.replies",
                "may not be below trust.level1.replies");
    }

    @Test
    void check_level1AccountDaysRaisedAboveLevel2_namesTheChangedLevel1Key() {
        var values = SettingValues.defaults().with(SiteSettingKeys.TRUST_LEVEL1_ACCOUNT_DAYS, 11);

        assertBroken(
                values,
                Set.of(SiteSettingKeys.TRUST_LEVEL1_ACCOUNT_DAYS.name()),
                "trust.level1.accountDays",
                "may not be above trust.level2.accountDays");
    }

    @Test
    void check_equalThresholds_areAllowed() {
        var values = SettingValues.defaults()
                .with(SiteSettingKeys.TRUST_LEVEL1_REPLIES, 20)
                .with(SiteSettingKeys.TRUST_LEVEL1_ACCOUNT_DAYS, 10);

        assertThatCode(() -> SettingRules.check(values, Set.of())).doesNotThrowAnyException();
    }

    @Test
    void check_forumLimitBelowTheLevelUnder_isBroken() {
        var values = SettingValues.defaults().with(SiteSettingKeys.threadsPerDay(2), OptionalInt.of(9));

        assertBroken(values, Set.of(), "forum.limits.level2.threadsPerDay", "below forum.limits.level1.threadsPerDay");
    }

    @Test
    void check_limitUnderNoLimit_isBrokenAndNoLimitOverALimitIsNot() {
        var broken = SettingValues.defaults().with(SiteSettingKeys.repliesPerDay(3), OptionalInt.of(50));
        assertBroken(broken, Set.of(), "forum.limits.level3.repliesPerDay", "below");

        var lifted = SettingValues.defaults().with(SiteSettingKeys.linksPerPost(1), OptionalInt.empty());
        assertThatCode(() -> SettingRules.check(lifted, Set.of())).doesNotThrowAnyException();

        var lowerLifted = SettingValues.defaults().with(SiteSettingKeys.linksPerPost(0), OptionalInt.empty());
        assertBroken(
                lowerLifted,
                Set.of(SiteSettingKeys.linksPerPost(0).name()),
                "forum.limits.level0.linksPerPost",
                "may not be above forum.limits.level1.linksPerPost");
    }

    @Test
    void get_unknownKey_isAProgrammingError() {
        var stranger = new com.edgefromzero.admin.facade.SettingKey<>(
                "x.y",
                com.edgefromzero.admin.facade.SettingGroup.SITE,
                new com.edgefromzero.admin.facade.SettingType.Flag(),
                true);

        assertThatThrownBy(() -> SettingValues.defaults().get(stranger)).isInstanceOf(IllegalArgumentException.class);
    }
}
