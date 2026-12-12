package com.edgefromzero.forum.reply.application;

import java.util.List;

/** One page of a Thread's Replies by number: {@code page} from 0, {@code size} 1–50. */
public record ReplyPage(List<ReplyView> items, int page, int size, long total) {}
