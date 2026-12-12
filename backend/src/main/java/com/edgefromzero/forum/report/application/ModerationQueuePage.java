package com.edgefromzero.forum.report.application;

import java.util.List;

/** One page of the Moderation queue, in the order the sort asks (ADM-04): {@code page} from 0, {@code size} 1–100. */
public record ModerationQueuePage(List<ModerationQueueItem> items, int page, int size, long total) {}
