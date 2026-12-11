package com.edgefromzero.content.post.application;

import com.edgefromzero.content.post.domain.RevisionReason;
import java.time.Instant;
import org.springframework.lang.Nullable;

/** One Revision (CMS-03): the sanitized body is shown only through {@code RichTextView}. */
public record RevisionView(
        int number,
        RevisionReason reason,
        String title,
        String excerpt,
        String bodyHtml,
        @Nullable String reviewComment,
        Instant createdAt,
        @Nullable AuthorView createdBy) {}
