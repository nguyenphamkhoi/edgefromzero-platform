package com.edgefromzero.admin.dashboard.domain;

import java.time.Instant;
import java.time.format.DateTimeParseException;

/**
 * The state of the last backup or restore test as the job wrote it (ADM-03, Phase 2 decision 32): one line
 * {@code <ISO time> <kind> <ok|failed> <detail>}. An absent, empty or unparsable line, or one of another kind, is
 * {@code unknown} with no time and no detail; it is never an error. {@code at} and {@code detail} may be null.
 */
public record StatusLine(String status, Instant at, String detail) {

    public static final String OK = "ok";
    public static final String FAILED = "failed";
    public static final String UNKNOWN = "unknown";

    /** The most characters of the detail kept. */
    public static final int DETAIL_MAX = 200;

    public static final StatusLine UNKNOWN_LINE = new StatusLine(UNKNOWN, null, null);

    /** Parses the first line of a status file; {@code kind} is {@code backup} or {@code restore}. */
    public static StatusLine parse(String line, String kind) {
        if (line == null || line.isBlank()) {
            return UNKNOWN_LINE;
        }
        var parts = line.strip().split("\\s+", 4);
        if (parts.length < 3 || !parts[1].equals(kind) || !(parts[2].equals(OK) || parts[2].equals(FAILED))) {
            return UNKNOWN_LINE;
        }
        Instant at;
        try {
            at = Instant.parse(parts[0]);
        } catch (DateTimeParseException e) {
            return UNKNOWN_LINE;
        }
        return new StatusLine(parts[2], at, parts.length == 4 ? detail(parts[3]) : null);
    }

    private static String detail(String text) {
        var stripped = text.strip();
        return stripped.length() <= DETAIL_MAX ? stripped : stripped.substring(0, DETAIL_MAX);
    }
}
