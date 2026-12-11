package com.edgefromzero.journal.image.domain;

import java.util.Objects;

/**
 * One value read from a chart image (JRN-07): the value, how sure the reader is (0.0–1.0) and the text it came from, at
 * most {@value #MAX_SOURCE_TEXT} characters. A reading only pre-fills a form; the member confirms every value (ADR 0019).
 */
public record ReadField<T>(T value, double confidence, String sourceText) {

    public static final int MAX_SOURCE_TEXT = 120;

    public ReadField {
        Objects.requireNonNull(value, "value");
        if (!(confidence >= 0.0 && confidence <= 1.0)) {
            throw new IllegalArgumentException("confidence must be between 0.0 and 1.0");
        }
        var text = sourceText == null ? "" : sourceText.strip();
        sourceText = text.length() > MAX_SOURCE_TEXT ? text.substring(0, MAX_SOURCE_TEXT) : text;
    }
}
