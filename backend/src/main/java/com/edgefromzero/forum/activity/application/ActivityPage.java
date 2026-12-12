package com.edgefromzero.forum.activity.application;

import java.util.List;

/** One page of a Member's activity list: {@code page} from 0, {@code size} 1–50. */
public record ActivityPage(List<ActivityItem> items, int page, int size, long total) {}
