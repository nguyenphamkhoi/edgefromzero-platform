package com.edgefromzero.journal.rule.application;

import com.edgefromzero.journal.rule.domain.Rule;
import java.time.Instant;
import java.util.UUID;

/** A Rule alert in the owner's data export: the Trade, the rule and its limit at the time. */
public record ExportedRuleAlert(UUID id, UUID tradeId, Rule rule, int limit, Instant createdAt) {}
