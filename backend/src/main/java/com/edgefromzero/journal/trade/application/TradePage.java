package com.edgefromzero.journal.trade.application;

import java.util.List;

/** One page of the Member's Trades, newest entry first: {@code page} from 0, {@code size} 1–100. */
public record TradePage(List<TradeListItem> items, int page, int size, long total) {}
