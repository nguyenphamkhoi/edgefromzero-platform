package com.edgefromzero.forum.thread.application;

import java.util.UUID;
import org.springframework.lang.Nullable;

/** The author shown with a Thread, read through {@code MemberDirectory}; a system Thread or a deleted account has none. */
public record ThreadAuthor(
        UUID id,
        String handle,
        String displayName,
        @Nullable String avatarUrl,
        int trustLevel) {}
