package com.edgefromzero.journal.export.application;

import java.io.IOException;
import java.io.OutputStream;

/**
 * Where the CSV goes, opened only once the export is allowed: the web layer sets the file's headers in {@link #open},
 * so a refusal ({@code 400 EXPORT_TOO_LARGE}) is answered as an ordinary problem, not as a download.
 */
@FunctionalInterface
public interface CsvTarget {

    /** The stream to write the file named {@code fileName} to. */
    OutputStream open(String fileName) throws IOException;
}
