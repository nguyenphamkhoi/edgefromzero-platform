package com.edgefromzero.forum.antispam.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * The anti-spam rules of one Member's trust level for one kind of post (FRM-14, ADR 0012, Phase 2 decisions 22 and 44),
 * as the site settings give them: how many such posts a day ({@code perDay}, empty for no limit), how many links one post
 * may hold ({@code linksPerPost}, empty for no limit), and the lowest levels whose posts may hold images and YouTube
 * videos. A level-0 post with a link waits for a Moderator.
 */
public record PostingRules(
        int trustLevel, OptionalInt perDay, OptionalInt linksPerPost, int imageMinLevel, int videoMinLevel) {

    /** The posting limits count the Member's own posts of the last 24 hours. */
    public static final Duration WINDOW = Duration.ofHours(24);

    /** What a post holds beyond its level's limits. */
    public enum MediaProblem {
        TOO_MANY_LINKS,
        IMAGES_NOT_ALLOWED,
        VIDEO_NOT_ALLOWED
    }

    public PostingRules {
        Objects.requireNonNull(perDay, "perDay");
        Objects.requireNonNull(linksPerPost, "linksPerPost");
    }

    /** Whether the Member may hold images in a post (also on upload). */
    public boolean imagesAllowed() {
        return trustLevel >= imageMinLevel;
    }

    /** The first limit {@code media} breaks, in the order links, images, videos; empty when it keeps them all. */
    public Optional<MediaProblem> mediaProblem(PostMedia media) {
        if (linksPerPost.isPresent() && media.links() > linksPerPost.getAsInt()) {
            return Optional.of(MediaProblem.TOO_MANY_LINKS);
        }
        if (media.images() > 0 && !imagesAllowed()) {
            return Optional.of(MediaProblem.IMAGES_NOT_ALLOWED);
        }
        if (media.videos() > 0 && trustLevel < videoMinLevel) {
            return Optional.of(MediaProblem.VIDEO_NOT_ALLOWED);
        }
        return Optional.empty();
    }

    /** A post of a trust-level-0 Member that holds a link waits for a Moderator before anyone else sees it. */
    public boolean waitsForApproval(PostMedia media) {
        return trustLevel == 0 && media.links() > 0;
    }

    /**
     * Empty while the Member may post again; otherwise the seconds until the oldest counted post ({@code oldest}) leaves
     * the 24-hour window, at least 1. {@code posted} is how many such posts the Member made in the window.
     */
    public Optional<Long> retryAfterSeconds(long posted, Instant oldest, Instant now) {
        if (perDay.isEmpty() || posted < perDay.getAsInt()) {
            return Optional.empty();
        }
        if (oldest == null) {
            return Optional.of(WINDOW.toSeconds());
        }
        var wait = Duration.between(now, oldest.plus(WINDOW));
        var seconds = wait.getSeconds() + (wait.getNano() > 0 ? 1 : 0);
        return Optional.of(Math.max(1, seconds));
    }
}
