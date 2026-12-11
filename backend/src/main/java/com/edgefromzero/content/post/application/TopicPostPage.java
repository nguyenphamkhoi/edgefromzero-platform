package com.edgefromzero.content.post.application;

import java.util.List;

/** One page of a Topic's Published Posts, newest first (CMS-05): {@code page} from 0, {@code size} 1–100. */
public record TopicPostPage(TopicView topic, List<PostSummary> items, int page, int size, long total) {}
