package com.edgefromzero.journal.review.domain;

import com.edgefromzero.journal.plan.domain.Emotion;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

/**
 * The fields of a Trade's Review (JRN-08) other than its Mistakes (they are {@code trade_mistakes}, JRN-09): whether the
 * plan was followed (required), the emotions after the Trade from the fixed list without repeats (decision 17) with an
 * intensity 1–5 exactly when one is chosen, what went well and the lesson (trimmed plain text, at most 2 000 characters
 * each, blank is none), and the lesson Post's id (a content Post, checked by the application).
 */
public record ReviewDetails(
        PlanFollowed planFollowed,
        List<Emotion> emotionsAfter,
        Integer emotionAfterIntensity,
        String wentWell,
        String lesson,
        UUID lessonPostId) {

    public static final int TEXT_MAX = 2000;

    public ReviewDetails {
        emotionsAfter = List.copyOf(emotionsAfter);
    }

    public static ReviewDetails of(
            String planFollowed,
            List<String> emotionsAfter,
            Integer emotionAfterIntensity,
            String wentWell,
            String lesson,
            UUID lessonPostId) {
        var followed = PlanFollowed.of(planFollowed);
        var emotions = emotions(emotionsAfter);
        if (emotions.isEmpty() && emotionAfterIntensity != null) {
            throw new ReviewRejectedException("emotionAfterIntensity needs at least one emotion.");
        }
        if (!emotions.isEmpty()
                && (emotionAfterIntensity == null || emotionAfterIntensity < 1 || emotionAfterIntensity > 5)) {
            throw new ReviewRejectedException("emotionAfterIntensity must be 1 to 5 when an emotion is chosen.");
        }
        return new ReviewDetails(
                followed,
                emotions,
                emotionAfterIntensity,
                text("wentWell", wentWell),
                text("lesson", lesson),
                lessonPostId);
    }

    private static String text(String field, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        var clean = value.strip();
        if (clean.length() > TEXT_MAX) {
            throw new ReviewRejectedException(field + " must be at most " + TEXT_MAX + " characters.");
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
            var emotion = emotion(value);
            if (!chosen.add(emotion)) {
                throw new ReviewRejectedException("emotionsAfter must not repeat an emotion.");
            }
            ordered.add(emotion);
        }
        return ordered;
    }

    private static Emotion emotion(String value) {
        if (value != null) {
            for (var emotion : Emotion.values()) {
                if (emotion.name().equals(value)) {
                    return emotion;
                }
            }
        }
        throw new ReviewRejectedException("emotionsAfter must be values of the fixed list (CALM … EXCITED).");
    }
}
