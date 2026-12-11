package com.edgefromzero.content.post.application;

import java.util.List;

/** One page of Published Posts, newest first (CMS-12): {@code page} from 0, {@code size} 1–100. */
public record PostSummaryPage(List<PostSummary> items, int page, int size, long total) {}
