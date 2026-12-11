package com.edgefromzero.content.post.application;

import java.util.List;

/** One page of a Post's Revisions, newest first: {@code page} from 0, {@code size} 1–100. */
public record RevisionPage(List<RevisionListItem> items, int page, int size, long total) {}
