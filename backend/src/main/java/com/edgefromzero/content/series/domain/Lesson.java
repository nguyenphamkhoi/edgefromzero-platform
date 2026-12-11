package com.edgefromzero.content.series.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** A Post as a Lesson of a Series; its position is its place in {@link Series#lessons()} (from 1). */
public record Lesson(UUID postId, Instant createdAt) {

    public Lesson {
        Objects.requireNonNull(postId, "postId");
        Objects.requireNonNull(createdAt, "createdAt");
    }
}
