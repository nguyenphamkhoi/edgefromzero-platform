package com.edgefromzero.common.storage;

/**
 * What an upload may be. {@code cropSquareSize} above 0 crops the centre square and scales it to that edge (avatars).
 */
public record ImageLimits(long maxBytes, long maxPixels, int cropSquareSize) {

    public static final long MAX_BYTES = 10L * 1024 * 1024;
    public static final long MAX_PIXELS = 40_000_000L;

    /** At most 10 MB and 40 megapixels (ADR 0010). */
    public static ImageLimits standard() {
        return new ImageLimits(MAX_BYTES, MAX_PIXELS, 0);
    }

    public ImageLimits cropSquare(int size) {
        return new ImageLimits(maxBytes, maxPixels, size);
    }
}
