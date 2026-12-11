package com.edgefromzero.journal.image.infrastructure;

import com.edgefromzero.journal.image.application.ChartImageReader;
import com.edgefromzero.journal.image.application.StoredImage;
import com.edgefromzero.journal.image.domain.ChartReading;

/**
 * The chart reader when this server has none ({@code CHART_READER=none}, the local default, or {@code tesseract} missing
 * on the path, ADR 0019): not available, and an empty reading if asked anyway.
 */
public final class NoChartImageReader implements ChartImageReader {

    @Override
    public boolean available() {
        return false;
    }

    @Override
    public ChartReading read(StoredImage image) {
        return ChartReading.EMPTY;
    }
}
