package com.edgefromzero.forum.thread.application;

import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * The Member writing: their id, whether the token holds {@code FORUM_MODERATE}, and the request's address for an audit
 * entry (null when there is none).
 */
public record ForumActor(
        UUID id, boolean moderator, @Nullable String ip) {}
