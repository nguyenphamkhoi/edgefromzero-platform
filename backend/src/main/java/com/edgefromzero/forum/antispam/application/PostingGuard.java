package com.edgefromzero.forum.antispam.application;

import com.edgefromzero.admin.facade.SiteSettingKeys;
import com.edgefromzero.admin.facade.SiteSettings;
import com.edgefromzero.common.captcha.CaptchaVerifier;
import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.RateLimitedException;
import com.edgefromzero.forum.antispam.domain.PostMedia;
import com.edgefromzero.forum.antispam.domain.PostingRules;
import com.edgefromzero.forum.thread.application.ForumActor;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.time.Clock;
import java.util.HashSet;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * FRM-14: the anti-spam checks of a new Thread or Reply, run by FRM-03's and FRM-04's application services after the
 * body is sanitized and the writer is read (ADR 0012, Phase 2 decisions 22 and 44). Every limit is read through
 * {@code SiteSettings} on each call; the trust level comes from {@code MemberDirectory} in the caller's transaction (no
 * copy, decision 11). A holder of {@code FORUM_MODERATE} is exempt from every limit.
 */
@Component
public class PostingGuard {

    private final SiteSettings settings;
    private final PostingStore posts;
    private final ForumImageStore images;
    private final CaptchaVerifier captcha;
    private final Clock clock;

    public PostingGuard(
            SiteSettings settings, PostingStore posts, ForumImageStore images, CaptchaVerifier captcha, Clock clock) {
        this.settings = settings;
        this.posts = posts;
        this.images = images;
        this.captcha = captcha;
        this.clock = clock;
    }

    /**
     * Checks a new post before anything is stored and answers whether it waits for a Moderator: the captcha
     * ({@code 400 CAPTCHA_FAILED}), the daily limit ({@code 429 RATE_LIMITED} with the seconds until the oldest counted
     * post leaves the 24-hour window), the links, images and videos of {@code sanitizedHtml}
     * ({@code 400 LINK_LIMIT_EXCEEDED}, {@code IMAGES_NOT_ALLOWED}, {@code VIDEO_NOT_ALLOWED}) and the images' owner
     * ({@code 400 VALIDATION_FAILED}). True for a trust-level-0 post with a link.
     */
    public boolean checkNewPost(
            ForumActor actor,
            MemberDirectory.Member writer,
            PostKind kind,
            String sanitizedHtml,
            @Nullable String captchaToken) {
        if (!captcha.verify(captchaToken, actor.ip())) {
            throw new BusinessException(CommonErrorCode.CAPTCHA_FAILED, "The bot check failed; try again.");
        }
        var media = PostMedia.of(sanitizedHtml);
        if (!actor.moderator()) {
            var rules = rules(writer.trustLevel(), kind);
            var now = clock.instant();
            var posted = posts.postedSince(actor.id(), kind, now.minus(PostingRules.WINDOW));
            var retryAfter = rules.retryAfterSeconds(posted.count(), posted.oldest(), now);
            if (retryAfter.isPresent()) {
                throw new RateLimitedException(retryAfter.get());
            }
            checkMedia(rules, media);
        }
        checkOwnImages(actor.id(), media);
        return !actor.moderator() && rules(writer.trustLevel(), kind).waitsForApproval(media);
    }

    /**
     * The media limits on an edit of the writer's own post (FRM-14 adds them to FRM-03's and FRM-04's edits, so an edit
     * cannot add what a new post may not hold); a Moderator is exempt. No daily count and no approval: an edit is not a
     * new post.
     */
    public void checkEdit(ForumActor actor, MemberDirectory.Member writer, String sanitizedHtml) {
        if (actor.moderator()) {
            return;
        }
        var media = PostMedia.of(sanitizedHtml);
        checkMedia(rules(writer.trustLevel(), PostKind.REPLY), media);
        checkOwnImages(actor.id(), media);
    }

    /** Whether the writer may upload and post images: a Moderator always, a Member from {@code imageMinLevel}. */
    public boolean imagesAllowed(ForumActor actor, MemberDirectory.Member writer) {
        return actor.moderator() || rules(writer.trustLevel(), PostKind.REPLY).imagesAllowed();
    }

    private PostingRules rules(int trustLevel, PostKind kind) {
        var level = Math.clamp(trustLevel, 0, SiteSettingKeys.MAX_LEVEL);
        var perDay = kind == PostKind.THREAD
                ? settings.get(SiteSettingKeys.threadsPerDay(level))
                : settings.get(SiteSettingKeys.repliesPerDay(level));
        return new PostingRules(
                level,
                perDay,
                settings.get(SiteSettingKeys.linksPerPost(level)),
                settings.get(SiteSettingKeys.FORUM_IMAGE_MIN_LEVEL),
                settings.get(SiteSettingKeys.FORUM_YOUTUBE_MIN_LEVEL));
    }

    private static void checkMedia(PostingRules rules, PostMedia media) {
        rules.mediaProblem(media).ifPresent(problem -> {
            throw switch (problem) {
                case TOO_MANY_LINKS ->
                    new BusinessException(
                            AntiSpamErrorCode.LINK_LIMIT_EXCEEDED,
                            "This post holds more links than your trust level allows ("
                                    + rules.linksPerPost().orElse(0) + ").");
                case IMAGES_NOT_ALLOWED ->
                    new BusinessException(
                            AntiSpamErrorCode.IMAGES_NOT_ALLOWED, "Your trust level does not allow images yet.");
                case VIDEO_NOT_ALLOWED ->
                    new BusinessException(
                            AntiSpamErrorCode.VIDEO_NOT_ALLOWED, "Your trust level does not allow videos yet.");
            };
        });
    }

    /** Every image of a Forum post is one the writer uploaded ({@code forum.images} with their id). */
    private void checkOwnImages(UUID writerId, PostMedia media) {
        if (media.foreignImages()) {
            throw notOwn();
        }
        if (media.imageKeys().isEmpty()) {
            return;
        }
        var owned = new HashSet<>(images.ownedBy(writerId, media.imageKeys()));
        if (!owned.containsAll(media.imageKeys())) {
            throw notOwn();
        }
    }

    private static BusinessException notOwn() {
        return new BusinessException(
                CommonErrorCode.VALIDATION_FAILED, "Images in a forum post must be images you uploaded.");
    }
}
