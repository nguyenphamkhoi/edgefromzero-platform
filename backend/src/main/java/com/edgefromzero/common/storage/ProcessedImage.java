package com.edgefromzero.common.storage;

/** A re-encoded image: no EXIF, XMP, ICC or text chunk is left in {@code bytes}. */
public record ProcessedImage(byte[] bytes, Format format, int width, int height) {

    public enum Format {
        PNG("png", "image/png"),
        JPEG("jpg", "image/jpeg");

        private final String extension;
        private final String contentType;

        Format(String extension, String contentType) {
            this.extension = extension;
            this.contentType = contentType;
        }

        /** The extension a storage key uses: {@code png} or {@code jpg}. */
        public String extension() {
            return extension;
        }

        public String contentType() {
            return contentType;
        }
    }

    public long size() {
        return bytes.length;
    }

    @Override
    public String toString() {
        return "ProcessedImage[" + format + " " + width + "x" + height + ", " + bytes.length + " bytes]";
    }
}
