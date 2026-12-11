package com.edgefromzero.identity.suggestion.application;

import org.springframework.lang.Nullable;

/** A Member offered by the {@code @} autocomplete (FRM-05): only what the public profile shows, never an id or e-mail. */
public record MemberSuggestion(
        String handle, String displayName, @Nullable String avatarUrl) {}
