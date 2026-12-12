package com.edgefromzero.journal.image.application;

import java.io.InputStream;
import java.util.List;

/**
 * A stored screenshot handed to a {@link ChartImageReader} after the owner check (JRN-07): its bytes (the caller closes
 * {@code content}), their type ({@code image/png} or {@code image/jpeg}) and the member's Instrument symbols, the only
 * symbols a reading may answer.
 */
public record StoredImage(InputStream content, String contentType, long size, List<String> instrumentSymbols) {

    public StoredImage {
        instrumentSymbols = List.copyOf(instrumentSymbols);
    }
}
