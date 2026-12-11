package com.edgefromzero.content.post.domain;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;

/**
 * The images a Post body refers to (CMS-07). A body may hold only Post images, {@code <img src="/media/content/…">},
 * whose storage key is {@code public/content/…}; before a Post is submitted, approved or edited while Published every
 * {@code <img>} needs a non-blank {@code alt}.
 */
public final class BodyImages {

    /** The public URL of a stored Post image: {@code /media/content/<yyyy>/<uuid>.png|jpg}. */
    private static final Pattern POST_IMAGE_SRC = Pattern.compile("/media/content(/[a-z0-9-]+)+\\.(png|jpg)");

    private static final String MEDIA = "/media/";
    private static final String PUBLIC = "public/";

    private BodyImages() {}

    /** One {@code <img>}: its {@code src} as written and its {@code alt} (empty when missing). */
    public record Image(String src, String alt) {

        public boolean postImage() {
            return POST_IMAGE_SRC.matcher(src).matches();
        }

        public boolean hasAlt() {
            return !alt.isBlank();
        }
    }

    public static List<Image> of(String html) {
        if (html == null || html.isEmpty()) {
            return List.of();
        }
        return Jsoup.parseBodyFragment(html).select("img").stream()
                .map(img -> new Image(img.attr("src"), img.attr("alt")))
                .toList();
    }

    /** Throws when an {@code <img>} refers to anything but a Post image (an outside URL, another module's file). */
    public static void requireOnlyPostImages(String html) {
        if (!of(html).stream().allMatch(Image::postImage)) {
            throw new PostRejectedException("Images in a post must be uploaded post images (/media/content/…).");
        }
    }

    /** True when some {@code <img>} has no alt text, or only blanks. */
    public static boolean altMissing(String html) {
        return !of(html).stream().allMatch(Image::hasAlt);
    }

    /** The storage keys of the Post images the body refers to, each once. */
    public static Set<String> keys(String html) {
        var keys = new LinkedHashSet<String>();
        for (var image : of(html)) {
            if (image.postImage()) {
                keys.add(keyOf(image.src()));
            }
        }
        return keys;
    }

    /** {@code /media/content/2026/x.png} → {@code public/content/2026/x.png}. */
    public static String keyOf(String src) {
        return PUBLIC + src.substring(MEDIA.length());
    }
}
