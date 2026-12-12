package com.edgefromzero.forum.antispam.domain;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;

/**
 * What a sanitized Forum post holds that the anti-spam limits count (FRM-14, ADR 0012): links ({@code a[href]}, except
 * the profile links of FRM-05's Mentions, {@code a[data-mention]}, which the server writes itself), images
 * ({@code img}) and YouTube videos ({@code [data-youtube-id]}). {@code imageKeys} are the storage keys of the images that
 * are Forum images ({@code /media/forum/…} is {@code public/forum/…}); {@code foreignImages} is true when some image is
 * not one (another module's file), which a Forum post may never hold.
 */
public record PostMedia(int links, int images, int videos, Set<String> imageKeys, boolean foreignImages) {

    /** The public address of a stored Forum image: {@code /media/forum/<yyyy>/<uuid>.png|jpg}. */
    private static final Pattern FORUM_IMAGE_SRC = Pattern.compile("/media/forum(/[a-z0-9-]+)+\\.(png|jpg)");

    private static final String MEDIA = "/media/";
    private static final String PUBLIC = "public/";

    public PostMedia {
        imageKeys = Set.copyOf(imageKeys);
    }

    /** Counts the media of {@code sanitizedHtml}, the output of the FORUM policy of the HTML sanitizer. */
    public static PostMedia of(String sanitizedHtml) {
        if (sanitizedHtml == null || sanitizedHtml.isEmpty()) {
            return new PostMedia(0, 0, 0, Set.of(), false);
        }
        var body = Jsoup.parseBodyFragment(sanitizedHtml).body();
        var keys = new LinkedHashSet<String>();
        var foreign = false;
        var images = body.select("img");
        for (var img : images) {
            var src = img.attr("src");
            if (FORUM_IMAGE_SRC.matcher(src).matches()) {
                keys.add(PUBLIC + src.substring(MEDIA.length()));
            } else {
                foreign = true;
            }
        }
        return new PostMedia(
                body.select("a[href]:not([data-mention])").size(),
                images.size(),
                body.select("[data-youtube-id]").size(),
                keys,
                foreign);
    }
}
