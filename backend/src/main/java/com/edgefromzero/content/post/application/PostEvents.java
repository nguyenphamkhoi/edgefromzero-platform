package com.edgefromzero.content.post.application;

import java.time.Instant;
import java.util.UUID;

/** The events of the Publishing workflow (ARCHITECTURE 6.4), published through the content outbox. */
public final class PostEvents {

    public static final String PUBLISHED = "content.post.published";
    public static final String UNPUBLISHED = "content.post.unpublished";
    public static final int VERSION = 1;

    private PostEvents() {}

    /** {@code content.post.published} v1: approve now or the scheduled job; {@code firstPublication} once per Post. */
    public record PostPublished(UUID postId, String slug, boolean firstPublication, Instant publishedAt) {}

    /** {@code content.post.unpublished} v1. */
    public record PostUnpublished(UUID postId) {}
}
