package com.edgefromzero.forum.thread.application;

import com.edgefromzero.forum.reaction.application.ReactionsView;
import com.edgefromzero.forum.readtracking.application.FirstUnread;
import com.edgefromzero.forum.tag.application.ThreadTag;
import com.edgefromzero.forum.thread.domain.Pinned;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A Thread page: its {@code id} (the target of a Report, FRM-12), the title (plain text), the first post's sanitized
 * HTML, the counts, and the {@code version} an edit sends back. {@code slug} is the canonical one; {@code editedAt} is null until the first edit. {@code acceptedAnswer}
 * (FRM-07) is the Reply shown under the first post, null while none is accepted. {@code hidden} is true only in a
 * Moderator's read of a hidden Thread (FRM-08); {@code pending} only in the author's read of their Thread that waits for
 * a Moderator's approval (FRM-14). {@code reactions} are the first post's (FRM-06), {@code mine} empty for a guest.
 * {@code tags} by name (FRM-02). {@code firstUnread} (FRM-15) is set only for a signed-in caller with an Unread Reply.
 */
public record ThreadView(
        UUID id,
        long number,
        String slug,
        String title,
        String bodyHtml,
        ThreadCategory category,
        @Nullable ThreadAuthor author,
        Instant createdAt,
        @Nullable Instant editedAt,
        Pinned pinned,
        boolean locked,
        int replyCount,
        long viewCount,
        boolean solved,
        long version,
        @Nullable AcceptedAnswerView acceptedAnswer,
        boolean hidden,
        ReactionsView reactions,
        List<ThreadTag> tags,
        @Nullable FirstUnread firstUnread,
        boolean pending) {}
