package com.edgefromzero.journal.plan.domain;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/**
 * The fields of a Trade's Plan (JRN-05), checked and trimmed plain text: thesis, higher-timeframe context, rationale and
 * invalidation at most 2 000 characters each (blank is none); confluences at most 20 items of 1–100 characters, a repeat
 * dropped (case-insensitively, the first spelling kept; decision 18); confidence 1–5 or none; emotions before from the
 * fixed list without repeats (decision 17), with an intensity 1–5 exactly when one is chosen; at most 40 checklist
 * answers with distinct item keys, in the order sent. The Plan's Setup is the Trade's, so it is not a field here.
 */
public record PlanDetails(
        String thesis,
        List<String> confluences,
        String htfContext,
        String rationale,
        String invalidation,
        Integer confidence,
        List<Emotion> emotionsBefore,
        Integer emotionBeforeIntensity,
        List<ChecklistAnswer> checklist) {

    public static final int TEXT_MAX = 2000;
    public static final int CONFLUENCES_MAX = 20;
    public static final int CONFLUENCE_MAX = 100;
    public static final int CHECKLIST_MAX = 40;

    /** A Trade without a written Plan. */
    public static final PlanDetails EMPTY =
            new PlanDetails(null, List.of(), null, null, null, null, List.of(), null, List.of());

    public PlanDetails {
        confluences = List.copyOf(confluences);
        emotionsBefore = List.copyOf(emotionsBefore);
        checklist = List.copyOf(checklist);
    }

    public static PlanDetails of(
            String thesis,
            List<String> confluences,
            String htfContext,
            String rationale,
            String invalidation,
            Integer confidence,
            List<String> emotionsBefore,
            Integer emotionBeforeIntensity,
            List<ChecklistAnswer> checklist) {
        if (confidence != null && (confidence < 1 || confidence > 5)) {
            throw new PlanRejectedException("confidence must be 1 to 5.");
        }
        var emotions = emotions(emotionsBefore);
        if (emotions.isEmpty() && emotionBeforeIntensity != null) {
            throw new PlanRejectedException("emotionBeforeIntensity needs at least one emotion.");
        }
        if (!emotions.isEmpty()
                && (emotionBeforeIntensity == null || emotionBeforeIntensity < 1 || emotionBeforeIntensity > 5)) {
            throw new PlanRejectedException("emotionBeforeIntensity must be 1 to 5 when an emotion is chosen.");
        }
        return new PlanDetails(
                text("thesis", thesis),
                confluences(confluences),
                text("htfContext", htfContext),
                text("rationale", rationale),
                text("invalidation", invalidation),
                confidence,
                emotions,
                emotionBeforeIntensity,
                checklist(checklist));
    }

    /** Complete (decision 16): thesis, invalidation and confidence are set. */
    public boolean complete() {
        return thesis != null && invalidation != null && confidence != null;
    }

    private static String text(String field, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        var clean = value.strip();
        if (clean.length() > TEXT_MAX) {
            throw new PlanRejectedException(field + " must be at most " + TEXT_MAX + " characters.");
        }
        return clean;
    }

    private static List<String> confluences(List<String> values) {
        if (values == null) {
            return List.of();
        }
        var seen = new HashSet<String>();
        var clean = new ArrayList<String>();
        for (var value : values) {
            var item = value == null ? "" : value.strip();
            if (item.isEmpty() || item.length() > CONFLUENCE_MAX) {
                throw new PlanRejectedException("confluences items must be 1 to " + CONFLUENCE_MAX + " characters.");
            }
            if (seen.add(item.toLowerCase(Locale.ROOT))) {
                clean.add(item);
            }
        }
        if (clean.size() > CONFLUENCES_MAX) {
            throw new PlanRejectedException("confluences must hold at most " + CONFLUENCES_MAX + " items.");
        }
        return clean;
    }

    private static List<Emotion> emotions(List<String> values) {
        if (values == null) {
            return List.of();
        }
        var chosen = EnumSet.noneOf(Emotion.class);
        var ordered = new ArrayList<Emotion>();
        for (var value : values) {
            var emotion = Emotion.of(value);
            if (!chosen.add(emotion)) {
                throw new PlanRejectedException("emotionsBefore must not repeat an emotion.");
            }
            ordered.add(emotion);
        }
        return ordered;
    }

    private static List<ChecklistAnswer> checklist(List<ChecklistAnswer> answers) {
        if (answers == null) {
            return List.of();
        }
        if (answers.size() > CHECKLIST_MAX) {
            throw new PlanRejectedException("checklist must hold at most " + CHECKLIST_MAX + " answers.");
        }
        var keys = new HashSet<String>();
        for (var answer : answers) {
            if (!keys.add(answer.itemKey())) {
                throw new PlanRejectedException("checklist must not answer an item twice.");
            }
        }
        return answers;
    }
}
