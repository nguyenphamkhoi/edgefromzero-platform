package com.edgefromzero.journal.rule.application;

import java.util.UUID;

/**
 * The payload of {@code journal.rule.breached} v1 (ARCHITECTURE 6.4, Phase 3 plan decision 27): ids, the rule and its
 * limit only; never money, an instrument, a price or text (ADR 0024).
 */
public record RuleBreached(UUID alertId, UUID userId, UUID tradeId, String rule, int limit) {

    public static final String TYPE = "journal.rule.breached";
    public static final int VERSION = 1;
}
