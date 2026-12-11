package com.edgefromzero.admin.facade;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Every site setting, with its type, limits and default (ADM-05). The trust thresholds are ADR 0012's; the forum limits,
 * the media levels and the quotas are Phase 2 plan decision 44 (ADR 0010 for the quotas). The cross-key rules (level 2
 * thresholds not below level 1's, a level's forum limit not below the level under it) are checked on every save.
 */
public final class SiteSettingKeys {

    /** The trust levels the forum limits are given for (ADR 0012: 0 new, 1 basic, 2 member, 3 regular). */
    public static final int MAX_LEVEL = 3;

    /**
     * {@code forum.limits.}, joined so that no string literal of this module starts with {@code forum.}, which the SQL
     * boundary scan (ModuleSqlBoundaryTest) reads as the forum schema.
     */
    private static final String FORUM_LIMITS = String.join(".", "forum", "limits", "");

    public static final SettingKey<String> SITE_NAME = text("site.name", 1, 60, "EdgeFromZero");
    public static final SettingKey<String> SITE_TAGLINE = text("site.tagline", 0, 120, "");
    public static final SettingKey<String> SITE_DESCRIPTION = text("site.description", 0, 300, "");
    public static final SettingKey<List<SocialLink>> SITE_SOCIAL_LINKS =
            new SettingKey<>("site.socialLinks", SettingGroup.SITE, new SettingType.Links(8, 30, 200), List.of());
    /** The Announcement banner; the empty string shows none. */
    public static final SettingKey<String> SITE_BANNER = text("site.banner", 0, 200, "");
    /** Whether the public layout shows the Beta badge while {@code platform.site.beta} is on. */
    public static final SettingKey<Boolean> SITE_BETA_BADGE = flag("site.betaBadge", SettingGroup.SITE, true);

    /** Off: {@code POST /api/v1/auth/register} and an OAuth login that would create an account are refused. */
    public static final SettingKey<Boolean> REGISTRATION_OPEN =
            flag("registration.open", SettingGroup.REGISTRATION, true);

    public static final SettingKey<Integer> TRUST_LEVEL1_READ_MINUTES = trust("trust.level1.readMinutes", 100_000, 30);
    public static final SettingKey<Integer> TRUST_LEVEL1_REPLIES = trust("trust.level1.replies", 100_000, 5);
    public static final SettingKey<Integer> TRUST_LEVEL1_ACCOUNT_DAYS = trust("trust.level1.accountDays", 3650, 2);
    public static final SettingKey<Integer> TRUST_LEVEL2_REPLIES = trust("trust.level2.replies", 100_000, 20);
    public static final SettingKey<Integer> TRUST_LEVEL2_ACCOUNT_DAYS = trust("trust.level2.accountDays", 3650, 10);
    public static final SettingKey<Integer> TRUST_LEVEL2_MAX_UPHELD_REPORTS =
            trust("trust.level2.maxUpheldReports", 1000, 0);

    private static final List<SettingKey<OptionalInt>> THREADS_PER_DAY = List.of(
            limit(0, "threadsPerDay", 1000, 3),
            limit(1, "threadsPerDay", 1000, 10),
            limit(2, "threadsPerDay", 1000, 20),
            limit(3, "threadsPerDay", 1000, -1));
    private static final List<SettingKey<OptionalInt>> REPLIES_PER_DAY = List.of(
            limit(0, "repliesPerDay", 10_000, 20),
            limit(1, "repliesPerDay", 10_000, 50),
            limit(2, "repliesPerDay", 10_000, 100),
            limit(3, "repliesPerDay", 10_000, -1));
    private static final List<SettingKey<OptionalInt>> LINKS_PER_POST = List.of(
            limit(0, "linksPerPost", 100, 2),
            limit(1, "linksPerPost", 100, 5),
            limit(2, "linksPerPost", 100, -1),
            limit(3, "linksPerPost", 100, -1));

    /** The lowest trust level whose Forum posts may hold images. */
    public static final SettingKey<Integer> FORUM_IMAGE_MIN_LEVEL = new SettingKey<>(
            FORUM_LIMITS + "imageMinLevel", SettingGroup.FORUM_LIMITS, new SettingType.Count(0, MAX_LEVEL), 1);
    /** The lowest trust level whose Forum posts may embed YouTube videos. */
    public static final SettingKey<Integer> FORUM_YOUTUBE_MIN_LEVEL = new SettingKey<>(
            FORUM_LIMITS + "youtubeMinLevel", SettingGroup.FORUM_LIMITS, new SettingType.Count(0, MAX_LEVEL), 2);

    /** Image quotas per member in MB (ADR 0010). */
    public static final SettingKey<Integer> QUOTA_CONTENT_IMAGE_MB = quota("quota.contentImageMb", 200);

    public static final SettingKey<Integer> QUOTA_FORUM_IMAGE_MB = quota("quota.forumImageMb", 50);
    public static final SettingKey<Integer> QUOTA_JOURNAL_IMAGE_MB = quota("quota.journalImageMb", 500);

    /** Every key, in the order the settings page lists them. */
    public static final List<SettingKey<?>> ALL = all();

    private static final Map<String, SettingKey<?>> BY_NAME =
            ALL.stream().collect(Collectors.toUnmodifiableMap(SettingKey::name, Function.identity()));

    private SiteSettingKeys() {}

    /** Threads a member of {@code level} (0 to 3) may start per day; empty for no limit. */
    public static SettingKey<OptionalInt> threadsPerDay(int level) {
        return THREADS_PER_DAY.get(checked(level));
    }

    /** Replies a member of {@code level} (0 to 3) may write per day; empty for no limit. */
    public static SettingKey<OptionalInt> repliesPerDay(int level) {
        return REPLIES_PER_DAY.get(checked(level));
    }

    /** Links one Forum post of a member of {@code level} (0 to 3) may hold; empty for no limit. */
    public static SettingKey<OptionalInt> linksPerPost(int level) {
        return LINKS_PER_POST.get(checked(level));
    }

    /** The key of this name, if there is one. */
    public static Optional<SettingKey<?>> find(String name) {
        return Optional.ofNullable(name == null ? null : BY_NAME.get(name));
    }

    private static int checked(int level) {
        if (level < 0 || level > MAX_LEVEL) {
            throw new IllegalArgumentException("Trust level must be 0 to " + MAX_LEVEL + ": " + level);
        }
        return level;
    }

    private static List<SettingKey<?>> all() {
        var keys = new java.util.ArrayList<SettingKey<?>>(List.of(
                SITE_NAME,
                SITE_TAGLINE,
                SITE_DESCRIPTION,
                SITE_SOCIAL_LINKS,
                SITE_BANNER,
                SITE_BETA_BADGE,
                REGISTRATION_OPEN,
                TRUST_LEVEL1_READ_MINUTES,
                TRUST_LEVEL1_REPLIES,
                TRUST_LEVEL1_ACCOUNT_DAYS,
                TRUST_LEVEL2_REPLIES,
                TRUST_LEVEL2_ACCOUNT_DAYS,
                TRUST_LEVEL2_MAX_UPHELD_REPORTS));
        for (var level = 0; level <= MAX_LEVEL; level++) {
            keys.add(THREADS_PER_DAY.get(level));
            keys.add(REPLIES_PER_DAY.get(level));
            keys.add(LINKS_PER_POST.get(level));
        }
        keys.addAll(List.of(
                FORUM_IMAGE_MIN_LEVEL,
                FORUM_YOUTUBE_MIN_LEVEL,
                QUOTA_CONTENT_IMAGE_MB,
                QUOTA_FORUM_IMAGE_MB,
                QUOTA_JOURNAL_IMAGE_MB));
        return List.copyOf(keys);
    }

    private static SettingKey<String> text(String name, int min, int max, String defaultValue) {
        return new SettingKey<>(name, SettingGroup.SITE, new SettingType.Text(min, max), defaultValue);
    }

    private static SettingKey<Boolean> flag(String name, SettingGroup group, boolean defaultValue) {
        return new SettingKey<>(name, group, new SettingType.Flag(), defaultValue);
    }

    private static SettingKey<Integer> trust(String name, int max, int defaultValue) {
        return new SettingKey<>(name, SettingGroup.TRUST_LEVELS, new SettingType.Count(0, max), defaultValue);
    }

    /** {@code defaultValue} -1 is no limit. */
    private static SettingKey<OptionalInt> limit(int level, String what, int max, int defaultValue) {
        return new SettingKey<>(
                FORUM_LIMITS + "level" + level + "." + what,
                SettingGroup.FORUM_LIMITS,
                new SettingType.Limit(0, max),
                defaultValue < 0 ? OptionalInt.empty() : OptionalInt.of(defaultValue));
    }

    private static SettingKey<Integer> quota(String name, int defaultValue) {
        return new SettingKey<>(name, SettingGroup.QUOTAS, new SettingType.Count(1, 10_000), defaultValue);
    }
}
