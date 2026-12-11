package com.edgefromzero.content.series.application;

/** Thrown by the store when {@code series_slug_uq} refused an insert. */
public class SeriesSlugTakenException extends RuntimeException {

    public SeriesSlugTakenException(Throwable cause) {
        super("The series slug is taken", cause);
    }
}
