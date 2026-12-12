package com.edgefromzero.forum.report.domain;

/** A Report or a Report decision breaks a rule of the domain; the application maps {@link #kind()} to an error code. */
public class ReportRejectedException extends RuntimeException {

    /** What kind of rule was broken. */
    public enum Kind {
        /** The request's values break a rule ({@code 400 VALIDATION_FAILED}). */
        INVALID,
        /** The decision does not fit the target ({@code 409 DECISION_NOT_ALLOWED}). */
        DECISION_NOT_ALLOWED
    }

    private final Kind kind;

    private ReportRejectedException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    static ReportRejectedException invalid(String message) {
        return new ReportRejectedException(Kind.INVALID, message);
    }

    static ReportRejectedException notAllowed(String message) {
        return new ReportRejectedException(Kind.DECISION_NOT_ALLOWED, message);
    }

    public Kind kind() {
        return kind;
    }
}
