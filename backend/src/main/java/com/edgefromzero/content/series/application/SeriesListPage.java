package com.edgefromzero.content.series.application;

import java.util.List;

/** One page of the staff Series list (Phase 2 decision 57): {@code page} from 0, {@code size} 1–100. */
public record SeriesListPage(List<SeriesListItem> items, int page, int size, long total) {}
