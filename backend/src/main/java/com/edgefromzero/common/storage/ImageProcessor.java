package com.edgefromzero.common.storage;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.storage.ProcessedImage.Format;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.springframework.stereotype.Component;

/**
 * Checks an uploaded image and re-encodes it so no metadata survives (ADR 0010 point 3). The format comes from the magic
 * bytes, the size and dimensions are checked before the pixels are decoded, and the output is written without any
 * metadata block: PNG stays PNG, JPEG stays JPEG at quality 0.9.
 */
@Component
public class ImageProcessor {

    private static final float JPEG_QUALITY = 0.9f;

    public ProcessedImage process(InputStream input, ImageLimits limits) {
        var raw = readBounded(input, limits.maxBytes());
        var format = detectFormat(raw);
        var image = decode(raw, format, limits.maxPixels());
        var normalised = normalise(image, format);
        var result = limits.cropSquareSize() > 0 ? cropSquare(normalised, limits.cropSquareSize()) : normalised;
        return new ProcessedImage(encode(result, format), format, result.getWidth(), result.getHeight());
    }

    private static byte[] readBounded(InputStream input, long maxBytes) {
        try {
            var bytes = input.readNBytes(Math.toIntExact(maxBytes) + 1);
            if (bytes.length > maxBytes) {
                throw tooLarge();
            }
            return bytes;
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the upload", e);
        }
    }

    private static Format detectFormat(byte[] raw) {
        if (raw.length >= 8
                && (raw[0] & 0xFF) == 0x89
                && raw[1] == 'P'
                && raw[2] == 'N'
                && raw[3] == 'G'
                && raw[4] == 0x0D
                && raw[5] == 0x0A
                && raw[6] == 0x1A
                && raw[7] == 0x0A) {
            return Format.PNG;
        }
        if (raw.length >= 3 && (raw[0] & 0xFF) == 0xFF && (raw[1] & 0xFF) == 0xD8 && (raw[2] & 0xFF) == 0xFF) {
            return Format.JPEG;
        }
        throw invalid();
    }

    private static BufferedImage decode(byte[] raw, Format format, long maxPixels) {
        var readerName = format == Format.PNG ? "png" : "jpeg";
        var readers = ImageIO.getImageReadersByFormatName(readerName);
        if (!readers.hasNext()) {
            throw invalid();
        }
        ImageReader reader = readers.next();
        try (ImageInputStream stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(raw))) {
            reader.setInput(stream, true, true);
            long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
            if (pixels > maxPixels) {
                throw tooLarge();
            }
            var image = reader.read(0);
            if (image == null) {
                throw invalid();
            }
            return image;
        } catch (IOException | RuntimeException e) {
            if (e instanceof BusinessException business) {
                throw business;
            }
            throw invalid();
        } finally {
            reader.dispose();
        }
    }

    /** RGB for JPEG (transparency flattened on white), RGB or ARGB for PNG; drops palettes, grey and 16-bit models. */
    private static BufferedImage normalise(BufferedImage image, Format format) {
        var alpha = format == Format.PNG && image.getColorModel().hasAlpha();
        var target = new BufferedImage(
                image.getWidth(), image.getHeight(), alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        var graphics = target.createGraphics();
        try {
            if (!alpha) {
                graphics.setColor(Color.WHITE);
                graphics.fillRect(0, 0, target.getWidth(), target.getHeight());
            }
            graphics.drawImage(image, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    private static BufferedImage cropSquare(BufferedImage image, int size) {
        var edge = Math.min(image.getWidth(), image.getHeight());
        var square = image.getSubimage((image.getWidth() - edge) / 2, (image.getHeight() - edge) / 2, edge, edge);
        var target = new BufferedImage(size, size, image.getType());
        var graphics = target.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(square, 0, 0, size, size, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    private static byte[] encode(BufferedImage image, Format format) {
        var writers = ImageIO.getImageWritersByFormatName(format == Format.PNG ? "png" : "jpeg");
        if (!writers.hasNext()) {
            throw new IllegalStateException("No ImageIO writer for " + format);
        }
        var writer = writers.next();
        var out = new ByteArrayOutputStream();
        try (var stream = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(stream);
            var param = writer.getDefaultWriteParam();
            if (format == Format.JPEG) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(JPEG_QUALITY);
            }
            // null metadata: the writer emits only the structural blocks, never the source's EXIF, XMP, ICC or text
            writer.write(null, new IIOImage(image, null, null), param);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not encode the image", e);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    private static BusinessException invalid() {
        return new BusinessException(StorageErrorCode.IMAGE_INVALID, "Only PNG and JPEG images can be uploaded.");
    }

    private static BusinessException tooLarge() {
        return new BusinessException(
                StorageErrorCode.IMAGE_TOO_LARGE, "The image is too large (at most 10 MB and 40 megapixels).");
    }
}
