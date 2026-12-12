package com.edgefromzero.journal.share.application;

import java.util.List;

/** One page of the member's Shared trades, newest first: {@code page} from 0, {@code size} 1–100. */
public record TradeSharePage(List<TradeShareView> items, int page, int size, long total) {}
