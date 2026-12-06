package com.edgefromzero.common.storage;

import java.io.InputStream;

/**
 * The port every module stores uploads through (ADR 0010). IO failures surface as {@link java.io.UncheckedIOException};
 * a missing file on {@link #open} and {@link #size} is a {@code NOT_FOUND} business error.
 */
public interface FileStorage {

    /** Stores {@code size} bytes read from {@code content} under {@code key}, replacing a file already there. */
    void put(StorageKey key, InputStream content, long size);

    InputStream open(StorageKey key);

    long size(StorageKey key);

    boolean exists(StorageKey key);

    /** Removes the file; a file that is not there is not an error. */
    void delete(StorageKey key);
}
