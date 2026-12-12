package com.edgefromzero.forum.report.application;

import java.util.List;

/** ADM-04: one page of hidden Threads and Replies, newest hidden first: {@code page} from 0, {@code size} 1–100. */
public record HiddenContentPage(List<HiddenContentItem> items, int page, int size, long total) {}
