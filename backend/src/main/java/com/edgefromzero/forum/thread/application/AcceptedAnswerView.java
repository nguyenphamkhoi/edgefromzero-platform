package com.edgefromzero.forum.thread.application;

import java.time.Instant;
import org.springframework.lang.Nullable;

/**
 * The Accepted answer shown under a Thread's first post (FRM-07): the Reply's number (the {@code #reply-<n>} anchor),
 * its author (null for a deleted account) and its sanitized HTML.
 */
public record AcceptedAnswerView(int number, @Nullable ThreadAuthor author, String bodyHtml, Instant createdAt) {}
