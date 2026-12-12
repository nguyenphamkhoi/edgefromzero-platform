package com.edgefromzero.journal.account.application;

import java.util.List;

/** One page of the owner's Trading accounts by name: {@code page} from 0, {@code size} 1–100. */
public record TradingAccountPage(List<TradingAccountView> items, int page, int size, long total) {}
