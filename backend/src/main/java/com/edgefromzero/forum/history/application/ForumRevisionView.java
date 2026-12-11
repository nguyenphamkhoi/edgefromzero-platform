package com.edgefromzero.forum.history.application;

import com.edgefromzero.forum.thread.application.ThreadAuthor;
import java.time.Instant;
import org.springframework.lang.Nullable;

/**
 * An earlier version of a post as the history shows it: its number, the title (a Thread's first post only, null for a
 * Reply), the sanitized body, and who replaced it when ({@code editedBy} null for a deleted account).
 */
public record ForumRevisionView(
        int revision,
        @Nullable String title,
        String bodyHtml,
        @Nullable ThreadAuthor editedBy,
        Instant editedAt) {}
