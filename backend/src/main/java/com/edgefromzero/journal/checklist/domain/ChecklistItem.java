package com.edgefromzero.journal.checklist.domain;

/**
 * One item of the Pre-trade checklist: a Rule of the chosen Setup ({@code rule:<setupId>:<position>}, position from 1)
 * or "Avoid: <Mistake>" for one of the Member's most frequent recent Mistakes ({@code avoid:<mistakeId>}). The key is
 * what a Plan's checklist answer refers to (JRN-05), the text what it stores with the answer.
 */
public record ChecklistItem(String itemKey, String text, Source source) {

    /** Where an item comes from. */
    public enum Source {
        SETUP_RULE,
        AVOID_MISTAKE
    }
}
