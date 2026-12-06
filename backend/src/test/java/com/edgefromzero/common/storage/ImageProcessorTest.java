package com.edgefromzero.common.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.storage.ProcessedImage.Format;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class ImageProcessorTest {

    private final ImageProcessor processor = new ImageProcessor();

    @Test
    void process_jpegWithGpsExif_returnsJpegWithoutApp1() throws IOException {
        var withExif = insertAfterSoi(jpeg(40, 30), app1Exif());
        assertThat(jpegMarkers(withExif)).contains(0xE1);

        var result = processor.process(new ByteArrayInputStream(withExif), ImageLimits.standard());

        assertThat(result.format()).isEqualTo(Format.JPEG);
        assertThat(result.width()).isEqualTo(40);
        assertThat(result.height()).isEqualTo(30);
        assertThat(jpegMarkers(result.bytes())).doesNotContain(0xE1, 0xE2, 0xED, 0xFE);
        assertThat(new String(result.bytes(), StandardCharsets.ISO_8859_1)).doesNotContain("Exif", "GPS");
        assertThat(ImageIO.read(new ByteArrayInputStream(result.bytes()))).isNotNull();
    }

    @Test
    void process_pngWithTextChunk_dropsTheChunkAndStaysPng() throws IOException {
        var withText = insertChunkAfterIhdr(png(20, 10, true), "tEXt", "Comment\0secret location".getBytes());
        assertThat(pngChunks(withText)).contains("tEXt");

        var result = processor.process(new ByteArrayInputStream(withText), ImageLimits.standard());

        assertThat(result.format()).isEqualTo(Format.PNG);
        assertThat(pngChunks(result.bytes())).doesNotContain("tEXt", "iTXt", "zTXt", "eXIf", "iCCP");
        var decoded = ImageIO.read(new ByteArrayInputStream(result.bytes()));
        assertThat(decoded.getColorModel().hasAlpha()).isTrue();
    }

    @Test
    void process_pngWithoutAlpha_staysRgb() throws IOException {
        var result = processor.process(new ByteArrayInputStream(png(8, 8, false)), ImageLimits.standard());

        assertThat(ImageIO.read(new ByteArrayInputStream(result.bytes()))
                        .getColorModel()
                        .hasAlpha())
                .isFalse();
    }

    @Test
    void process_headerOf50Megapixels_isRefusedAsTooLargeBeforeDecoding() {
        var header = pngHeaderOnly(10_000, 5_000);

        assertThatThrownBy(() -> processor.process(new ByteArrayInputStream(header), ImageLimits.standard()))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(StorageErrorCode.IMAGE_TOO_LARGE));
    }

    @Test
    void process_moreBytesThanTheLimit_isRefusedAsTooLarge() throws IOException {
        var limits = new ImageLimits(100, ImageLimits.MAX_PIXELS, 0);
        var big = png(64, 64, true);

        assertThatThrownBy(() -> processor.process(new ByteArrayInputStream(big), limits))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(StorageErrorCode.IMAGE_TOO_LARGE));
    }

    @Test
    void process_gif_isRefusedAsInvalid() {
        assertInvalid("GIF89a\u0001\u0000\u0001\u0000".getBytes(StandardCharsets.ISO_8859_1));
    }

    @Test
    void process_textFileNamedLikeAnImage_isRefusedAsInvalid() {
        assertInvalid("not an image at all".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void process_truncatedPng_isRefusedAsInvalid() throws IOException {
        var png = png(30, 30, true);

        assertInvalid(Arrays.copyOf(png, png.length / 2));
    }

    @Test
    void process_emptyInput_isRefusedAsInvalid() {
        assertInvalid(new byte[0]);
    }

    @Test
    void process_cropSquare_returnsTheCentreScaledToTheEdge() throws IOException {
        var result = processor.process(
                new ByteArrayInputStream(jpeg(200, 100)), ImageLimits.standard().cropSquare(64));

        assertThat(result.width()).isEqualTo(64);
        assertThat(result.height()).isEqualTo(64);
    }

    private void assertInvalid(byte[] bytes) {
        assertThatThrownBy(() -> processor.process(new ByteArrayInputStream(bytes), ImageLimits.standard()))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(StorageErrorCode.IMAGE_INVALID));
    }

    private static byte[] jpeg(int width, int height) throws IOException {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < width; x++) {
            image.setRGB(x, x % height, 0xFF3366);
        }
        var out = new ByteArrayOutputStream();
        ImageIO.write(image, "jpeg", out);
        return out.toByteArray();
    }

    private static byte[] png(int width, int height, boolean alpha) throws IOException {
        var image = new BufferedImage(width, height, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        image.setRGB(1, 1, 0x80FF0000);
        var out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static byte[] app1Exif() {
        var payload = "Exif\0\0GPSLatitude 10.7769 GPSLongitude 106.7009".getBytes(StandardCharsets.ISO_8859_1);
        var segment = ByteBuffer.allocate(4 + payload.length);
        segment.put((byte) 0xFF)
                .put((byte) 0xE1)
                .putShort((short) (payload.length + 2))
                .put(payload);
        return segment.array();
    }

    private static byte[] insertAfterSoi(byte[] jpeg, byte[] segment) {
        var out = new ByteArrayOutputStream();
        out.write(jpeg, 0, 2);
        out.writeBytes(segment);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }

    /** The marker bytes of the segments before the start of scan. */
    private static List<Integer> jpegMarkers(byte[] jpeg) {
        var markers = new ArrayList<Integer>();
        int i = 2;
        while (i + 3 < jpeg.length && (jpeg[i] & 0xFF) == 0xFF) {
            int marker = jpeg[i + 1] & 0xFF;
            markers.add(marker);
            if (marker == 0xDA) {
                break;
            }
            i += 2 + (((jpeg[i + 2] & 0xFF) << 8) | (jpeg[i + 3] & 0xFF));
        }
        return markers;
    }

    private static byte[] insertChunkAfterIhdr(byte[] png, String type, byte[] data) {
        var out = new ByteArrayOutputStream();
        int afterIhdr = 8 + 12 + 13;
        out.write(png, 0, afterIhdr);
        out.writeBytes(chunk(type, data));
        out.write(png, afterIhdr, png.length - afterIhdr);
        return out.toByteArray();
    }

    private static byte[] pngHeaderOnly(int width, int height) {
        var ihdr = ByteBuffer.allocate(13)
                .putInt(width)
                .putInt(height)
                .put((byte) 8)
                .put((byte) 6)
                .put((byte) 0)
                .put((byte) 0)
                .put((byte) 0)
                .array();
        var out = new ByteArrayOutputStream();
        out.writeBytes(new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
        out.writeBytes(chunk("IHDR", ihdr));
        return out.toByteArray();
    }

    private static byte[] chunk(String type, byte[] data) {
        var typeBytes = type.getBytes(StandardCharsets.US_ASCII);
        var crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        return ByteBuffer.allocate(12 + data.length)
                .putInt(data.length)
                .put(typeBytes)
                .put(data)
                .putInt((int) crc.getValue())
                .array();
    }

    private static List<String> pngChunks(byte[] png) {
        var types = new ArrayList<String>();
        int i = 8;
        while (i + 8 <= png.length) {
            int length = ByteBuffer.wrap(png, i, 4).getInt();
            types.add(new String(png, i + 4, 4, StandardCharsets.US_ASCII));
            i += 12 + length;
        }
        return types;
    }
}
