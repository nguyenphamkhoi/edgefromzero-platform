package com.edgefromzero.admin.facade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashSet;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

class SiteSettingKeysTest {

    @Test
    void all_namesAreUniqueAndFitOneSave() {
        var names = new HashSet<String>();
        SiteSettingKeys.ALL.forEach(key -> names.add(key.name()));

        assertThat(names).hasSize(SiteSettingKeys.ALL.size());
        assertThat(SiteSettingKeys.ALL).hasSize(30);
        assertThat(names).allMatch(name -> name.length() <= 100);
    }

    @Test
    void defaults_areThoseOfAdr0012AndDecision44() {
        assertThat(SiteSettingKeys.SITE_NAME.defaultValue()).isEqualTo("EdgeFromZero");
        assertThat(SiteSettingKeys.REGISTRATION_OPEN.defaultValue()).isTrue();
        assertThat(SiteSettingKeys.SITE_BETA_BADGE.defaultValue()).isTrue();
        assertThat(SiteSettingKeys.TRUST_LEVEL1_READ_MINUTES.defaultValue()).isEqualTo(30);
        assertThat(SiteSettingKeys.TRUST_LEVEL1_REPLIES.defaultValue()).isEqualTo(5);
        assertThat(SiteSettingKeys.TRUST_LEVEL1_ACCOUNT_DAYS.defaultValue()).isEqualTo(2);
        assertThat(SiteSettingKeys.TRUST_LEVEL2_REPLIES.defaultValue()).isEqualTo(20);
        assertThat(SiteSettingKeys.TRUST_LEVEL2_ACCOUNT_DAYS.defaultValue()).isEqualTo(10);
        assertThat(SiteSettingKeys.TRUST_LEVEL2_MAX_UPHELD_REPORTS.defaultValue())
                .isZero();
        assertThat(SiteSettingKeys.threadsPerDay(0).defaultValue()).isEqualTo(OptionalInt.of(3));
        assertThat(SiteSettingKeys.repliesPerDay(0).defaultValue()).isEqualTo(OptionalInt.of(20));
        assertThat(SiteSettingKeys.linksPerPost(0).defaultValue()).isEqualTo(OptionalInt.of(2));
        assertThat(SiteSettingKeys.threadsPerDay(1).defaultValue()).isEqualTo(OptionalInt.of(10));
        assertThat(SiteSettingKeys.repliesPerDay(1).defaultValue()).isEqualTo(OptionalInt.of(50));
        assertThat(SiteSettingKeys.linksPerPost(1).defaultValue()).isEqualTo(OptionalInt.of(5));
        assertThat(SiteSettingKeys.threadsPerDay(2).defaultValue()).isEqualTo(OptionalInt.of(20));
        assertThat(SiteSettingKeys.repliesPerDay(2).defaultValue()).isEqualTo(OptionalInt.of(100));
        assertThat(SiteSettingKeys.linksPerPost(2).defaultValue()).isEmpty();
        assertThat(SiteSettingKeys.threadsPerDay(3).defaultValue()).isEmpty();
        assertThat(SiteSettingKeys.repliesPerDay(3).defaultValue()).isEmpty();
        assertThat(SiteSettingKeys.linksPerPost(3).defaultValue()).isEmpty();
        assertThat(SiteSettingKeys.FORUM_IMAGE_MIN_LEVEL.defaultValue()).isEqualTo(1);
        assertThat(SiteSettingKeys.FORUM_YOUTUBE_MIN_LEVEL.defaultValue()).isEqualTo(2);
        assertThat(SiteSettingKeys.QUOTA_CONTENT_IMAGE_MB.defaultValue()).isEqualTo(200);
        assertThat(SiteSettingKeys.QUOTA_FORUM_IMAGE_MB.defaultValue()).isEqualTo(50);
        assertThat(SiteSettingKeys.QUOTA_JOURNAL_IMAGE_MB.defaultValue()).isEqualTo(500);
    }

    @Test
    void find_knownAndUnknownNames() {
        assertThat(SiteSettingKeys.find("quota.forumImageMb")).contains(SiteSettingKeys.QUOTA_FORUM_IMAGE_MB);
        assertThat(SiteSettingKeys.find("forum.limits.level3.linksPerPost")).contains(SiteSettingKeys.linksPerPost(3));
        assertThat(SiteSettingKeys.find("nope")).isEmpty();
        assertThat(SiteSettingKeys.find(null)).isEmpty();
    }

    @Test
    void levelKeys_outsideZeroToThree_areAProgrammingError() {
        assertThatThrownBy(() -> SiteSettingKeys.threadsPerDay(4)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SiteSettingKeys.repliesPerDay(-1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SiteSettingKeys.linksPerPost(9)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void settingKey_requiresEveryPart() {
        assertThatThrownBy(() -> new SettingKey<>("a.b", SettingGroup.SITE, new SettingType.Flag(), null))
                .isInstanceOf(NullPointerException.class);
    }
}
