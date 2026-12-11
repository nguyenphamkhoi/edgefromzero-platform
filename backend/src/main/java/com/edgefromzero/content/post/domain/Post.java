package com.edgefromzero.content.post.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * The Post aggregate (CMS-01). A new Post is a Draft owned by its Author; an edit changes the content, the body and,
 * while the Slug is not frozen, the Slug that follows the title. CMS-02 adds the workflow transitions.
 */
public final class Post {

    private final UUID id;
    private String slug;
    private PostContent content;
    private PostBody body;
    private final PostStatus status;
    private final UUID authorId;
    private final Instant publishedAt;
    private final Instant scheduledAt;
    private final Instant firstPublishedAt;
    private final boolean slugFrozen;
    private final Instant updatedContentAt;
    private final Instant createdAt;
    private Instant updatedAt;
    private long version;

    /** Every column, as stored; {@code authorId} is null once the Author's account is deleted. */
    public Post(
            UUID id,
            String slug,
            PostContent content,
            PostBody body,
            PostStatus status,
            UUID authorId,
            Instant publishedAt,
            Instant scheduledAt,
            Instant firstPublishedAt,
            boolean slugFrozen,
            Instant updatedContentAt,
            Instant createdAt,
            Instant updatedAt,
            long version) {
        this.id = Objects.requireNonNull(id, "id");
        this.slug = Objects.requireNonNull(slug, "slug");
        this.content = Objects.requireNonNull(content, "content");
        this.body = Objects.requireNonNull(body, "body");
        this.status = Objects.requireNonNull(status, "status");
        this.authorId = authorId;
        this.publishedAt = publishedAt;
        this.scheduledAt = scheduledAt;
        this.firstPublishedAt = firstPublishedAt;
        this.slugFrozen = slugFrozen;
        this.updatedContentAt = updatedContentAt;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
        this.version = version;
    }

    /** A new Draft owned by {@code authorId}, version 0. */
    public static Post draft(UUID id, UUID authorId, String slug, PostContent content, PostBody body, Instant now) {
        Objects.requireNonNull(authorId, "authorId");
        return new Post(
                id, slug, content, body, PostStatus.DRAFT, authorId, null, null, null, false, null, now, now, 0);
    }

    /** An Author reaches only their own Posts; a holder of {@code POST_PUBLISH} reaches every Post. */
    public boolean reachableBy(UUID editorId, boolean seesAll) {
        return seesAll || (authorId != null && authorId.equals(editorId));
    }

    /** True when an edit to {@code newTitle} needs a new Slug: the title changed and the Slug is not frozen. */
    public boolean slugFollows(String newTitle) {
        return !slugFrozen && !content.title().equals(newTitle);
    }

    /**
     * Replaces the content and body; {@code newSlug} (null keeps the Slug) is allowed only while the Slug is not frozen.
     * The version is the stored one until the store has written the edit ({@link #stored()}).
     */
    public void edit(PostContent newContent, PostBody newBody, String newSlug, Instant now) {
        if (newSlug != null && !newSlug.equals(slug)) {
            if (slugFrozen) {
                throw new IllegalStateException("The slug of post " + id + " is frozen");
            }
            slug = newSlug;
        }
        content = Objects.requireNonNull(newContent, "newContent");
        body = Objects.requireNonNull(newBody, "newBody");
        updatedAt = now;
    }

    /** Called by the store after a successful conditional update: the version it wrote. */
    public void stored() {
        version++;
    }

    public UUID id() {
        return id;
    }

    public String slug() {
        return slug;
    }

    public PostContent content() {
        return content;
    }

    public PostBody body() {
        return body;
    }

    public PostStatus status() {
        return status;
    }

    public UUID authorId() {
        return authorId;
    }

    public Instant publishedAt() {
        return publishedAt;
    }

    public Instant scheduledAt() {
        return scheduledAt;
    }

    public Instant firstPublishedAt() {
        return firstPublishedAt;
    }

    public boolean slugFrozen() {
        return slugFrozen;
    }

    public Instant updatedContentAt() {
        return updatedContentAt;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public long version() {
        return version;
    }
}
