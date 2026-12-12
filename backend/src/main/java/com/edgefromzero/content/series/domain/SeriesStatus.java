package com.edgefromzero.content.series.domain;

import java.util.Arrays;

/** Whether more Lessons are coming (GLOSSARY: Series); stored and shown as {@link #value()}. */
public enum SeriesStatus {
    ONGOING("ongoing"),
    COMPLETED("completed");

    private final String value;

    SeriesStatus(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    /** The status of a stored or requested value; anything else is refused. */
    public static SeriesStatus of(String value) {
        return Arrays.stream(values())
                .filter(status -> status.value.equals(value))
                .findFirst()
                .orElseThrow(() -> new SeriesRejectedException("status must be ongoing or completed."));
    }
}
