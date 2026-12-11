package com.edgefromzero.content.post.application;

import org.springframework.lang.Nullable;

/** The Author of a Published Post as guests see it: the public profile only, read through {@code MemberDirectory}. */
public record PublicAuthor(
        String handle, String displayName, @Nullable String avatarUrl) {}
