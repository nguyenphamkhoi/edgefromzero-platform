package com.edgefromzero.content.discussion.application;

import com.edgefromzero.content.post.application.PublicAuthor;
import java.time.Instant;
import org.springframework.lang.Nullable;

/**
 * A Reply of a Discussion thread on the Post page: {@code excerpt} is its plain text, at most 200 characters (rendered
 * as text, never as HTML); {@code author} is null for a deleted account (shown as "Deleted member").
 */
public record DiscussionReplyView(int number, @Nullable PublicAuthor author, String excerpt, Instant createdAt) {}
