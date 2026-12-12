package com.edgefromzero.journal.plan.domain;

/**
 * The answer to one Pre-trade checklist item (the items are built by JRN-12), stored with the item's text at the time:
 * {@code itemKey} 1–80 characters, {@code itemText} 1–200, {@code answer} {@code YES}, {@code NO} or {@code NA}.
 */
public record ChecklistAnswer(String itemKey, String itemText, Answer answer) {

    public static final int KEY_MAX = 80;
    public static final int TEXT_MAX = 200;

    /** Yes, no or not applicable; a {@code NO} blocks nothing. */
    public enum Answer {
        YES,
        NO,
        NA
    }

    public static ChecklistAnswer of(String itemKey, String itemText, String answer) {
        var key = itemKey == null ? "" : itemKey.strip();
        if (key.isEmpty() || key.length() > KEY_MAX) {
            throw new PlanRejectedException("checklist itemKey must be 1 to " + KEY_MAX + " characters.");
        }
        var text = itemText == null ? "" : itemText.strip();
        if (text.isEmpty() || text.length() > TEXT_MAX) {
            throw new PlanRejectedException("checklist itemText must be 1 to " + TEXT_MAX + " characters.");
        }
        return new ChecklistAnswer(key, text, answer(answer));
    }

    private static Answer answer(String value) {
        if (value != null) {
            for (var answer : Answer.values()) {
                if (answer.name().equals(value)) {
                    return answer;
                }
            }
        }
        throw new PlanRejectedException("checklist answer must be YES, NO or NA.");
    }
}
