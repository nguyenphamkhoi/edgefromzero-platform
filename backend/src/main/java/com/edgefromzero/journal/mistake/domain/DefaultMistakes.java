package com.edgefromzero.journal.mistake.domain;

import static com.edgefromzero.journal.mistake.domain.MistakeGroup.EXECUTION;
import static com.edgefromzero.journal.mistake.domain.MistakeGroup.PLAN;
import static com.edgefromzero.journal.mistake.domain.MistakeGroup.PSYCHOLOGY;
import static com.edgefromzero.journal.mistake.domain.MistakeGroup.RISK;

import java.util.List;

/**
 * The default Mistakes copied into a Member's own list on the first read (JRN-09 §3, Phase 3 plan decision 6). A seed
 * key never changes once released: it is what keeps a default from being copied twice.
 */
public final class DefaultMistakes {

    public static final List<DefaultMistake> ALL = List.of(
            new DefaultMistake("plan-outside-setups", PLAN, "Traded outside my setups"),
            new DefaultMistake("plan-ignored-htf", PLAN, "Ignored the higher-timeframe context"),
            new DefaultMistake("plan-no-invalidation", PLAN, "No invalidation defined"),
            new DefaultMistake("execution-before-confirmation", EXECUTION, "Entered before confirmation"),
            new DefaultMistake("execution-early-exit", EXECUTION, "Early exit"),
            new DefaultMistake("execution-moved-stop-loss", EXECUTION, "Moved stop-loss"),
            new DefaultMistake("execution-late-entry", EXECUTION, "Late entry (chased)"),
            new DefaultMistake("risk-oversized", RISK, "Oversized"),
            new DefaultMistake("risk-no-stop-loss", RISK, "No stop-loss at entry"),
            new DefaultMistake("risk-widened-stop-loss", RISK, "Widened the stop-loss"),
            new DefaultMistake("psychology-revenge", PSYCHOLOGY, "Revenge trade"),
            new DefaultMistake("psychology-fomo", PSYCHOLOGY, "FOMO entry"),
            new DefaultMistake("psychology-overtrading", PSYCHOLOGY, "Overtrading"),
            new DefaultMistake("psychology-hesitated", PSYCHOLOGY, "Hesitated on a valid setup"));

    private DefaultMistakes() {}
}
