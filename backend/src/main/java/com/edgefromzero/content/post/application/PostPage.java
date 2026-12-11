package com.edgefromzero.content.post.application;

import java.util.List;

/** One page of the staff Post list (Phase 2 decision 57): {@code page} from 0, {@code size} 1–100. */
public record PostPage(List<PostListItem> items, int page, int size, long total) {}
