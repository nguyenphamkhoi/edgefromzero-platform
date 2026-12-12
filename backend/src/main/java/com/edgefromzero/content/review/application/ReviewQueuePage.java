package com.edgefromzero.content.review.application;

import java.util.List;

/** One page of the Review queue, oldest submission first: {@code page} from 0, {@code size} 1–100. */
public record ReviewQueuePage(List<ReviewQueueItem> items, int page, int size, long total) {}
