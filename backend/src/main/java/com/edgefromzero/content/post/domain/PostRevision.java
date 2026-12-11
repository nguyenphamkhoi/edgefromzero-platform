package com.edgefromzero.content.post.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A Revision of a Post (CMS-03): its title, Excerpt and sanitized body as saved, numbered from 1 per Post. {@code
 * createdBy} is the account id of who made the change, or {@code system}; {@code reviewComment} is the send-back Review
 * comment, null on every Revision but a sent-back {@code SUBMIT} one.
 */
public record PostRevision(
        UUID postId,
        int number,
        RevisionReason reason,
        String title,
        String excerpt,
        String bodyHtml,
        String reviewComment,
        Instant createdAt,
        String createdBy) {

    public PostRevision {
        Objects.requireNonNull(postId, "postId");
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(excerpt, "excerpt");
        Objects.requireNonNull(bodyHtml, "bodyHtml");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(createdBy, "createdBy");
        if (number < 1) {
            throw new IllegalArgumentException("A revision number starts at 1");
        }
    }
}
