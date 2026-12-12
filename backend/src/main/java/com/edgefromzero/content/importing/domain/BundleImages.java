package com.edgefromzero.content.importing.domain;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The images one post of the Import bundle declares (decision 7): each with its file {@code name} in the request, its
 * {@code ref} (a path in the post folder, or a root-relative path the built page names) and its {@code sha256}. Resolves
 * an image address of the built page or a cover path to the original: {@code /_astro/<name>.<hash>.<ext>} to the post
 * folder's {@code <name>.*}, a root-relative path to the image of the same path, a relative path to the post folder's
 * file. Only PNG and JPEG can be imported; another format refuses the post naming the file.
 */
public final class BundleImages {

    /** The most images one post may declare (MIG-01 section 5). */
    public static final int MAX = 50;

    /** One declared image. */
    public record Image(String name, String ref, String sha256, long bytes) {

        /** The address the converted body uses until the image is stored: one per {@code sha256}. */
        public String placeholder() {
            return PLACEHOLDER_PREFIX + sha256 + ".png";
        }
    }

    /** {@code /media/content/sha256/<hex>.png}: passes the sanitizer's image rule and names the image by its hash. */
    public static final String PLACEHOLDER_PREFIX = "/media/content/sha256/";

    private static final Pattern ASTRO = Pattern.compile("/_astro/(.+)\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9]+");
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9._-]{0,199}");
    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");
    private static final List<String> IMPORTABLE = List.of("png", "jpg", "jpeg");

    private final List<Image> images;

    public BundleImages(List<Image> declared) {
        if (declared.size() > MAX) {
            throw new ImportRefusedException("A post may declare at most 50 images.");
        }
        var names = new HashSet<String>();
        for (var image : declared) {
            if (image.name() == null || !NAME.matcher(image.name()).matches()) {
                throw new ImportRefusedException("image name '" + image.name() + "' is not a plain file name.");
            }
            if (!names.add(image.name())) {
                throw new ImportRefusedException("image name '" + image.name() + "' is declared twice.");
            }
            if (image.ref() == null || image.ref().isBlank()) {
                throw new ImportRefusedException("image " + image.name() + " has no ref.");
            }
            if (image.sha256() == null || !SHA256.matcher(image.sha256()).matches()) {
                throw new ImportRefusedException("image " + image.name() + " has no valid sha256.");
            }
        }
        this.images = List.copyOf(declared);
    }

    public List<Image> all() {
        return images;
    }

    /**
     * The original of an image address of the built page; null for an outside image ({@code http:}, {@code https:},
     * {@code data:}), which the conversion drops with a warning.
     */
    public Image resolve(String src) {
        var path = path(src);
        var lower = path.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http:")
                || lower.startsWith("https:")
                || lower.startsWith("data:")
                || path.startsWith("//")) {
            return null;
        }
        if (path.isEmpty()) {
            throw new ImportRefusedException("An image has no address.");
        }
        var astro = ASTRO.matcher(path);
        if (astro.matches()) {
            var base = astro.group(1);
            return importable(images.stream()
                    .filter(image -> inFolder(image) && baseName(image.ref()).equals(base))
                    .min(Comparator.comparing((Image image) -> isImportable(image) ? 0 : 1)
                            .thenComparing(Image::ref))
                    .orElseThrow(() -> new ImportRefusedException(
                            "image " + path + " has no original '" + base + ".*' in the post folder of the bundle.")));
        }
        if (path.startsWith("/")) {
            return importable(images.stream()
                    .filter(image -> image.ref().equals(path))
                    .findFirst()
                    .orElseThrow(() -> new ImportRefusedException("image " + path + " is not in the bundle.")));
        }
        var relative = path.startsWith("./") ? path.substring(2) : path;
        return importable(images.stream()
                .filter(image -> inFolder(image) && image.ref().equals(relative))
                .findFirst()
                .orElseThrow(() -> new ImportRefusedException("image " + path + " is not in the post folder.")));
    }

    private static Image importable(Image image) {
        if (!isImportable(image)) {
            var dot = image.name().lastIndexOf('.');
            var format = dot < 0
                    ? "without an extension"
                    : image.name().substring(dot + 1).toUpperCase(Locale.ROOT);
            throw new ImportRefusedException("image " + image.name() + " is " + format
                    + ": only PNG and JPEG can be imported; convert it to PNG or JPEG and build the bundle again.");
        }
        return image;
    }

    private static boolean isImportable(Image image) {
        var dot = image.name().lastIndexOf('.');
        return dot > 0 && IMPORTABLE.contains(image.name().substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    private static boolean inFolder(Image image) {
        return !image.ref().startsWith("/");
    }

    /** {@code img/chart.png} → {@code chart}. */
    private static String baseName(String ref) {
        var file = ref.substring(ref.lastIndexOf('/') + 1);
        var dot = file.lastIndexOf('.');
        return dot <= 0 ? file : file.substring(0, dot);
    }

    /** The address without query or fragment, percent-decoded. */
    private static String path(String src) {
        var value = src == null ? "" : src.strip();
        var cut = value.length();
        for (var mark : new char[] {'?', '#'}) {
            var at = value.indexOf(mark);
            if (at >= 0 && at < cut) {
                cut = at;
            }
        }
        value = value.substring(0, cut);
        try {
            return URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException broken) {
            return value;
        }
    }
}
