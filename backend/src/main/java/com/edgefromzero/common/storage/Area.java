package com.edgefromzero.common.storage;

/**
 * The two areas of the storage root: {@code public} is served at {@code /media} (Caddy in production), {@code private}
 * only by the app after the owner check.
 */
public enum Area {
    PUBLIC("public"),
    PRIVATE("private");

    private final String directory;

    Area(String directory) {
        this.directory = directory;
    }

    public String directory() {
        return directory;
    }
}
