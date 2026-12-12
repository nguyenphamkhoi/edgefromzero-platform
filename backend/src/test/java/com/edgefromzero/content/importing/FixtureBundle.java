package com.edgefromzero.content.importing;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The Import bundle of the fixture old site ({@code scripts/import-blog/test/fixture-site}), built the way
 * {@code scripts/import-blog/build-bundle.mjs} builds it, with every post and Series Slug given a per-test prefix so the
 * integration tests that share one database never meet each other's rows.
 */
final class FixtureBundle {

    static final Path SITE = Path.of("..", "scripts", "import-blog", "test", "fixture-site");

    private static final Set<String> IMAGE_EXTENSIONS = Set.of("png", "jpg", "jpeg", "gif", "webp", "avif", "svg");
    private static final Pattern IMG_SRC = Pattern.compile("<img\\b[^>]*?\\ssrc\\s*=\\s*\"([^\"]*)\"");
    private static final Pattern SERIES_LINE = Pattern.compile("(?m)^series: (\\S+)$");

    record Image(String name, String ref, String sha256, long bytes, byte[] content) {}

    record Post(String slug, String frontmatter, String html, List<Image> images) {

        Map<String, Object> json() {
            var json = new LinkedHashMap<String, Object>();
            json.put("slug", slug);
            json.put("frontmatter", frontmatter);
            json.put("html", html);
            json.put(
                    "images",
                    images.stream()
                            .map(image -> Map.of(
                                    "name", image.name(),
                                    "ref", image.ref(),
                                    "sha256", image.sha256(),
                                    "bytes", image.bytes()))
                            .toList());
            return json;
        }

        Post withFrontmatter(String text) {
            return new Post(slug, text, html, images);
        }

        Post withHtml(String text) {
            return new Post(slug, frontmatter, text, images);
        }
    }

    record Series(String slug, String yaml) {}

    private final String prefix;
    private final Map<String, Post> posts = new LinkedHashMap<>();
    private final List<Series> series = new ArrayList<>();

    FixtureBundle(String prefix) {
        this.prefix = prefix;
        try {
            try (Stream<Path> files = Files.list(SITE.resolve("content/series"))) {
                for (var file : files.sorted().toList()) {
                    var name = file.getFileName().toString().replaceAll("\\.ya?ml$", "");
                    series.add(new Series(prefix + name, Files.readString(file)));
                }
            }
            try (Stream<Path> folders = Files.list(SITE.resolve("content/posts"))) {
                for (var folder : folders.sorted().toList()) {
                    var original = folder.getFileName().toString();
                    posts.put(original, post(folder, original));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    String slug(String original) {
        return prefix + original;
    }

    Post post(String original) {
        return posts.get(original);
    }

    List<Post> posts() {
        return List.copyOf(posts.values());
    }

    List<Series> series() {
        return series;
    }

    private Post post(Path folder, String original) throws IOException {
        var text = Files.readString(folder.resolve("index.mdx"));
        var lines = text.split("\n", -1);
        var end = 1;
        while (!lines[end].strip().equals("---")) {
            end++;
        }
        var frontmatter = String.join("\n", List.of(lines).subList(1, end)) + "\n";
        frontmatter = SERIES_LINE.matcher(frontmatter).replaceAll("series: " + prefix + "$1");
        var html = Files.readString(SITE.resolve("dist/posts/" + original + "/index.html"));
        var images = new ArrayList<Image>();
        try (Stream<Path> files = Files.walk(folder)) {
            for (var file : files.filter(Files::isRegularFile).sorted().toList()) {
                var name = file.getFileName().toString();
                var extension = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
                if (IMAGE_EXTENSIONS.contains(extension)) {
                    var ref = folder.relativize(file).toString().replace('\\', '/');
                    images.add(image(ref.replaceAll("[^A-Za-z0-9._-]+", "-"), ref, Files.readAllBytes(file)));
                }
            }
        }
        var roots = new LinkedHashSet<String>();
        var matcher = IMG_SRC.matcher(html);
        while (matcher.find()) {
            var src = matcher.group(1).split("[?#]", 2)[0];
            if (src.startsWith("/") && !src.startsWith("//") && !src.startsWith("/_astro/")) {
                roots.add(URLDecoder.decode(src, StandardCharsets.UTF_8));
            }
        }
        for (var root : roots) {
            var file = SITE.resolve("dist" + root);
            var name = "root-" + String.join("-", List.of(root.substring(1).split("/")));
            images.add(image(name, root, Files.readAllBytes(file)));
        }
        return new Post(prefix + original, frontmatter, html, images);
    }

    static Image image(String name, String ref, byte[] bytes) {
        return new Image(name, ref, sha256(bytes), bytes.length, bytes);
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
