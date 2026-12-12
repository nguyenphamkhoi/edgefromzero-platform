package com.edgefromzero.journal.weeklyreview.domain;

/**
 * The owner's texts of a Weekly review: the notes and the focus for the next week, plain text, trimmed, at most
 * {@value #TEXT_MAX} characters each, a blank text stored as none (null).
 */
public record ReviewNotes(String notes, String focusNextWeek) {

    public static final int TEXT_MAX = 4000;

    public static final ReviewNotes NONE = new ReviewNotes(null, null);

    /** The texts of a request; one longer than {@value #TEXT_MAX} characters is a {@link WeeklyReviewRejectedException}. */
    public static ReviewNotes of(String notes, String focusNextWeek) {
        return new ReviewNotes(text("notes", notes), text("focusNextWeek", focusNextWeek));
    }

    private static String text(String field, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        var clean = value.strip();
        if (clean.length() > TEXT_MAX) {
            throw new WeeklyReviewRejectedException(field + " must be at most " + TEXT_MAX + " characters.");
        }
        return clean;
    }
}
