package com.edgefromzero.forum.history.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * A revision (FRM-09): the version of a post that an edit replaced, numbered from 1 per post. {@code replyId} is null for
 * a Thread's first post, which alone has a {@code title}; {@code editedBy} made the edit at {@code editedAt}.
 */
public record Revision(
        UUID threadId, UUID replyId, int revision, String title, String bodyHtml, UUID editedBy, Instant editedAt) {}
