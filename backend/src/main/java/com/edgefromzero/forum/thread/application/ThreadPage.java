package com.edgefromzero.forum.thread.application;

import java.util.List;

/** One page of a Thread list: {@code page} from 0, {@code size} 1–50. */
public record ThreadPage(List<ThreadListItem> items, int page, int size, long total) {}
