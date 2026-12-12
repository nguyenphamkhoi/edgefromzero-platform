package com.edgefromzero.journal.weeklyreview.application;

import java.util.List;

/** One page of the Member's Weekly reviews, newest week first: {@code page} from 0, {@code size} 1–100. */
public record WeeklyReviewPage(List<WeeklyReviewSummary> items, int page, int size, long total) {}
