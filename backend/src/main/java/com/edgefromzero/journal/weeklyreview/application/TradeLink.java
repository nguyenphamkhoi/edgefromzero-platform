package com.edgefromzero.journal.weeklyreview.application;

import com.edgefromzero.journal.trade.domain.Direction;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * The best or worst Trade of a Weekly review as it is now: its Instrument's symbol, direction, R-multiple (null without
 * an initial SL) and net result. Read live by the stored id; a Trade deleted since the snapshot has no link.
 */
public record TradeLink(UUID tradeId, String symbol, Direction direction, BigDecimal rMultiple, BigDecimal netResult) {}
