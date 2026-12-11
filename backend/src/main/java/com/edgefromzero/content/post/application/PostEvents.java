package com.edgefromzero.content.post.application;

import java.time.Instant;
import java.util.UUID;

/** The events of the Publishing workflow and the slug change (ARCHITECTURE 6.4), published through the content outbox. */
public final class PostEvents {

    public static final String PUBLISHED = "content.post.published";
    public static final String UNPUBLISHED = "content.post.unpublished";
    public static final String SLUG_CHANGED = "content.post.slug-changed";
    public static final int VERSION = 1;

    private PostEvents() {}

    /** {@code content.post.published} v1: approve now or the scheduled job; {@code firstPublication} once per Post. */
    public record PostPublished(UUID postId, String slug, boolean firstPublication, Instant publishedAt) {}

    /** {@code content.post.unpublished} v1. */
    public record PostUnpublished(UUID postId) {}

    /** {@code content.post.slug-changed} v1 (CMS-06): in the transaction that changes the Slug and writes the Redirect. */
    public record PostSlugChanged(UUID postId, String oldSlug, String newSlug) {}
}
