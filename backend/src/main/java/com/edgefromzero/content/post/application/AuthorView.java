package com.edgefromzero.content.post.application;

import java.util.UUID;
import org.springframework.lang.Nullable;

/** The Author shown with a Post, read through {@code MemberDirectory}; a deleted Author is no AuthorView at all. */
public record AuthorView(
        UUID id,
        String handle,
        String displayName,
        @Nullable String avatarUrl) {}
