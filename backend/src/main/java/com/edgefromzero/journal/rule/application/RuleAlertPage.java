package com.edgefromzero.journal.rule.application;

import java.util.List;

/** One page of the Member's Rule alerts, newest first: {@code page} from 0, {@code size} 1–100. */
public record RuleAlertPage(List<RuleAlertView> items, int page, int size, long total) {}
