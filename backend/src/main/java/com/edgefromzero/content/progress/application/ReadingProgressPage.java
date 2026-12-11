package com.edgefromzero.content.progress.application;

import java.util.List;

/** One page of the Member's Reading progress, newest first: {@code page} from 0, {@code size} 1–100. */
public record ReadingProgressPage(List<ReadingProgressItem> items, int page, int size, long total) {}
