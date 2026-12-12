package com.edgefromzero.content.post.application;

import java.util.List;

/** One page of Published Gotchas, newest first (CMS-05): {@code page} from 0, {@code size} 1–100. */
public record GotchaPage(List<GotchaEntry> items, int page, int size, long total) {}
