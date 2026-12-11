package com.edgefromzero.content.discussion.application;

import java.util.List;

/**
 * A Post's Discussion thread as readers see it under the Post: its address {@code url} ({@code /forum/t/<n>/<slug>}),
 * the count of shown Replies, whether it is locked (the Post was unpublished once and the thread takes no Reply), and
 * the three newest visible Replies, oldest of them first.
 */
public record DiscussionThreadView(
        long number,
        String slug,
        String url,
        int replyCount,
        boolean locked,
        List<DiscussionReplyView> latestReplies) {}
