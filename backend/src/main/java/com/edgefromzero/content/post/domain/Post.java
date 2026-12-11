package com.edgefromzero.content.post.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * The Post aggregate (CMS-01). A new Post is a Draft owned by its Author; an edit changes the content, the body and,
 * while the Slug is not frozen, the Slug that follows the title. CMS-02 adds the Publishing workflow: the only
 * transitions are those of CMS-02 section 2, every other (status, action) pair throws {@link PostTransitionException}.
 */
public final class Post {

    private final UUID id;
    private String slug;
    private PostContent content;
    private PostBody body;
    private PostStatus status;
    private final UUID authorId;
    private Instant publishedAt;
    private Instant scheduledAt;
    private Instant firstPublishedAt;
    private boolean slugFrozen;
    private Instant updatedContentAt;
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
     * The version is the stored one until the store has written the edit ({@link #stored()}). An In review or Scheduled
     * Post cannot be edited; an edit of a Published Post sets {@code updated_content_at}.
     */
    public void edit(PostContent newContent, PostBody newBody, String newSlug, Instant now) {
        if (status == PostStatus.IN_REVIEW || status == PostStatus.SCHEDULED) {
            throw new PostNotEditableException(status);
        }
        if (newSlug != null && !newSlug.equals(slug)) {
            if (slugFrozen) {
                throw new IllegalStateException("The slug of post " + id + " is frozen");
            }
            slug = newSlug;
        }
        content = Objects.requireNonNull(newContent, "newContent");
        body = Objects.requireNonNull(newBody, "newBody");
        updatedAt = now;
        if (status == PostStatus.PUBLISHED) {
            updatedContentAt = now; // an edit of a Published Post is live at once
        }
    }

    /**
     * CMS-06: an Administrator changes the frozen Slug, always together with a Redirect from the old path (written by
     * the application in the same transaction). A Slug that is not frozen still follows the title, so it is refused.
     */
    public void changeSlug(String newSlug, Instant now) {
        if (!slugFrozen) {
            throw new IllegalStateException("The slug of post " + id + " is not frozen");
        }
        slug = Objects.requireNonNull(newSlug, "newSlug");
        updatedAt = now;
    }

    /** An Author asks for review: Draft or Unpublished to In review; a Post without body text cannot be submitted. */
    public void submit(Instant now) {
        require("submitted", PostStatus.DRAFT, PostStatus.UNPUBLISHED);
        if (body.text().isBlank()) {
            throw new PostRejectedException("The post needs a body before it is submitted.");
        }
        status = PostStatus.IN_REVIEW;
        updatedAt = now;
    }

    /**
     * An Administrator approves now: In review to Published. Returns true on the Post's first publication, which sets
     * {@code first_published_at} and freezes the Slug.
     */
    public boolean approveNow(Instant now) {
        require("approved", PostStatus.IN_REVIEW);
        return publish(now);
    }

    /** An Administrator approves at {@code at}, which must be after {@code now}: In review to Scheduled. */
    public void schedule(Instant at, Instant now) {
        require("scheduled", PostStatus.IN_REVIEW);
        Objects.requireNonNull(at, "at");
        if (!at.isAfter(now)) {
            throw new PostRejectedException("publishAt must be in the future.");
        }
        status = PostStatus.SCHEDULED;
        scheduledAt = at;
        updatedAt = now;
    }

    /** An Administrator sends the Post back: In review or Scheduled to Draft; the scheduled time is cleared. */
    public void sendBack(Instant now) {
        require("sent back", PostStatus.IN_REVIEW, PostStatus.SCHEDULED);
        status = PostStatus.DRAFT;
        scheduledAt = null;
        updatedAt = now;
    }

    /** The job publishes a Scheduled Post: the same effects as approve now. Returns true on the first publication. */
    public boolean publishScheduled(Instant now) {
        require("published by the schedule", PostStatus.SCHEDULED);
        return publish(now);
    }

    /** An Administrator takes a Published Post off the site: Published to Unpublished. */
    public void unpublish(Instant now) {
        require("unpublished", PostStatus.PUBLISHED);
        status = PostStatus.UNPUBLISHED;
        updatedAt = now;
    }

    private boolean publish(Instant now) {
        var first = firstPublishedAt == null;
        status = PostStatus.PUBLISHED;
        publishedAt = now;
        scheduledAt = null;
        if (first) {
            firstPublishedAt = now;
        }
        slugFrozen = true;
        updatedAt = now;
        return first;
    }

    private void require(String action, PostStatus... allowed) {
        for (var candidate : allowed) {
            if (status == candidate) {
                return;
            }
        }
        throw new PostTransitionException(status, action);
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
