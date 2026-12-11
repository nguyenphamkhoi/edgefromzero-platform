package com.edgefromzero.forum.antispam.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.admin.facade.SiteSettingKeys;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.common.error.RateLimitedException;
import com.edgefromzero.forum.antispam.FakeForumImageStore;
import com.edgefromzero.forum.antispam.FakePostingStore;
import com.edgefromzero.forum.thread.application.ForumActor;
import com.edgefromzero.identity.facade.MemberDirectory;
import com.edgefromzero.testsupport.FakeSiteSettings;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PostingGuardTest {

    private static final Instant NOW = Instant.parse("2026-12-12T18:00:00Z");
    private static final String LINK = "<p><a href=\"https://example.com\">x</a></p>";

    private FakeSiteSettings settings;
    private FakePostingStore posts;
    private FakeForumImageStore images;
    private AtomicReference<String> seenToken;
    private boolean captchaPasses;
    private PostingGuard guard;
    private ForumActor actor;
    private ForumActor moderator;

    @BeforeEach
    void setUp() {
        settings = new FakeSiteSettings();
        posts = new FakePostingStore();
        images = new FakeForumImageStore();
        seenToken = new AtomicReference<>();
        captchaPasses = true;
        guard = new PostingGuard(
                settings,
                posts,
                images,
                (token, ip) -> {
                    seenToken.set(token + "@" + ip);
                    return captchaPasses;
                },
                Clock.fixed(NOW, ZoneOffset.UTC));
        actor = new ForumActor(UUID.randomUUID(), false, "203.0.113.9");
        moderator = new ForumActor(UUID.randomUUID(), true, "203.0.113.10");
    }

    private static MemberDirectory.Member writer(ForumActor actor, int level) {
        return new MemberDirectory.Member(actor.id(), "ada", "Ada", null, level, Set.of("MEMBER"), null);
    }

    private boolean check(ForumActor who, int level, PostKind kind, String html) {
        return guard.checkNewPost(who, writer(who, level), kind, html, "token");
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    @Test
    void checkNewPost_plainPostOfLevelZero_passesVisible_andVerifiesTheCaptchaWithTheIp() {
        assertThat(check(actor, 0, PostKind.THREAD, "<p>Hello</p>")).isFalse();
        assertThat(seenToken.get()).isEqualTo("token@203.0.113.9");
    }

    @Test
    void checkNewPost_captchaRefuses_isCaptchaFailed() {
        captchaPasses = false;

        assertCode(() -> check(actor, 2, PostKind.REPLY, "<p>Hello</p>"), CommonErrorCode.CAPTCHA_FAILED);
        assertCode(() -> check(moderator, 0, PostKind.REPLY, "<p>Hello</p>"), CommonErrorCode.CAPTCHA_FAILED);
    }

    @Test
    void checkNewPost_levelZeroWithLink_waitsForApproval_levelOneDoesNot() {
        assertThat(check(actor, 0, PostKind.REPLY, LINK)).isTrue();
        assertThat(check(actor, 1, PostKind.REPLY, LINK)).isFalse();
    }

    @Test
    void checkNewPost_overTheLinkLimit_isLinkLimitExceeded() {
        var three = "<p><a href=\"https://a.example\">a</a><a href=\"https://b.example\">b</a>"
                + "<a href=\"https://c.example\">c</a></p>";

        assertCode(() -> check(actor, 0, PostKind.THREAD, three), AntiSpamErrorCode.LINK_LIMIT_EXCEEDED);
        assertThat(check(actor, 2, PostKind.THREAD, three)).isFalse();
    }

    @Test
    void checkNewPost_imageAtLevelZero_videoAtLevelOne_areRefused() {
        assertCode(
                () -> check(actor, 0, PostKind.REPLY, "<p>x</p><img src=\"/media/forum/2026/a.png\">"),
                AntiSpamErrorCode.IMAGES_NOT_ALLOWED);
        assertCode(
                () -> check(actor, 1, PostKind.REPLY, "<div data-youtube-id=\"dQw4w9WgXcQ\"></div>"),
                AntiSpamErrorCode.VIDEO_NOT_ALLOWED);
    }

    @Test
    void checkNewPost_imageOfLevelOne_mustBeTheirOwnUpload() {
        var key = "public/forum/2026/own.png";
        images.insert(new ForumImageStore.ForumImage(UUID.randomUUID(), actor.id(), key, 10, 1, 1, NOW));
        images.insert(new ForumImageStore.ForumImage(
                UUID.randomUUID(), UUID.randomUUID(), "public/forum/2026/other.png", 10, 1, 1, NOW));

        assertThat(check(actor, 1, PostKind.REPLY, "<p>x</p><img src=\"/media/forum/2026/own.png\">"))
                .isFalse();
        assertCode(
                () -> check(actor, 1, PostKind.REPLY, "<p>x</p><img src=\"/media/forum/2026/other.png\">"),
                CommonErrorCode.VALIDATION_FAILED);
        assertCode(
                () -> check(actor, 1, PostKind.REPLY, "<p>x</p><img src=\"/media/avatars/2026/a.png\">"),
                CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void checkNewPost_atTheDailyLimit_isRateLimitedUntilTheOldestLeavesTheWindow() {
        posts.posted(actor.id(), PostKind.THREAD, NOW.minus(Duration.ofHours(20)));
        posts.posted(actor.id(), PostKind.THREAD, NOW.minus(Duration.ofHours(2)));
        posts.posted(actor.id(), PostKind.THREAD, NOW.minus(Duration.ofHours(1)));
        posts.posted(actor.id(), PostKind.REPLY, NOW.minus(Duration.ofHours(1)));
        posts.posted(actor.id(), PostKind.THREAD, NOW.minus(Duration.ofHours(25)));

        assertThatThrownBy(() -> check(actor, 0, PostKind.THREAD, "<p>x</p>"))
                .isInstanceOfSatisfying(
                        RateLimitedException.class,
                        e -> assertThat(e.retryAfterSeconds())
                                .isEqualTo(Duration.ofHours(4).toSeconds()));
        assertThat(check(actor, 0, PostKind.REPLY, "<p>x</p>")).isFalse();
        assertThat(check(actor, 1, PostKind.THREAD, "<p>x</p>")).isFalse();
    }

    @Test
    void checkNewPost_followsAChangedSetting() {
        posts.posted(actor.id(), PostKind.REPLY, NOW.minus(Duration.ofHours(1)));
        settings.set(SiteSettingKeys.repliesPerDay(0), OptionalInt.of(1));

        assertThatThrownBy(() -> check(actor, 0, PostKind.REPLY, "<p>x</p>")).isInstanceOf(RateLimitedException.class);

        settings.set(SiteSettingKeys.repliesPerDay(0), OptionalInt.of(2));
        settings.set(SiteSettingKeys.linksPerPost(0), OptionalInt.of(0));
        assertCode(() -> check(actor, 0, PostKind.REPLY, LINK), AntiSpamErrorCode.LINK_LIMIT_EXCEEDED);
        settings.set(SiteSettingKeys.FORUM_IMAGE_MIN_LEVEL, 0);
        assertThat(guard.imagesAllowed(actor, writer(actor, 0))).isTrue();
    }

    @Test
    void checkNewPost_moderator_isExemptFromEveryLimitAndNeverWaits() {
        for (var i = 0; i < 5; i++) {
            posts.posted(moderator.id(), PostKind.THREAD, NOW.minus(Duration.ofMinutes(i + 1)));
        }
        var many = "<p>" + "<a href=\"https://a.example\">a</a>".repeat(4)
                + "</p><div data-youtube-id=\"dQw4w9WgXcQ\"></div>";

        assertThat(check(moderator, 0, PostKind.THREAD, many)).isFalse();
        assertThat(guard.imagesAllowed(moderator, writer(moderator, 0))).isTrue();
    }

    @Test
    void checkEdit_keepsTheMediaLimits_moderatorExempt() {
        var three = "<p><a href=\"https://a.example\">a</a><a href=\"https://b.example\">b</a>"
                + "<a href=\"https://c.example\">c</a></p>";

        assertCode(() -> guard.checkEdit(actor, writer(actor, 0), three), AntiSpamErrorCode.LINK_LIMIT_EXCEEDED);
        guard.checkEdit(actor, writer(actor, 0), LINK);
        guard.checkEdit(moderator, writer(moderator, 0), three);
    }
}
