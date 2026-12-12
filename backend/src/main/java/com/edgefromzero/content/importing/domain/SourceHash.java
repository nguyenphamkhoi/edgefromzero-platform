package com.edgefromzero.content.importing.domain;

import com.edgefromzero.content.topic.domain.TopicName;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Source hash of an imported Post (decision 10 of the Phase 4 plan): SHA-256 over the canonical import, the mapped
 * frontmatter fields as JSON in a fixed key order, the converted body with every image address replaced by its
 * {@code sha256} placeholder, and the Cover's {@code sha256}. A rebuild of the old site that only renames its assets gives
 * the same hash, so a re-import changes nothing. 64 lower-case hex digits ({@code content.posts.source_hash}).
 */
public final class SourceHash {

    private SourceHash() {}

    /**
     * @param slug the post's Slug
     * @param frontmatter the mapped frontmatter
     * @param body the sanitized body with image placeholders
     * @param coverSha256 the Cover's {@code sha256}, null without a Cover
     */
    public static String of(String slug, ImportedFrontmatter frontmatter, String body, String coverSha256) {
        var content = frontmatter.content();
        var fields = new LinkedHashMap<String, Object>();
        fields.put("slug", slug);
        fields.put("title", content.title());
        fields.put("excerpt", content.excerpt());
        fields.put("kind", content.kind().value());
        fields.put("errorText", content.errorText());
        fields.put("youtubeId", content.youtubeId());
        fields.put("repoRef", content.repoRef());
        fields.put("cover", coverSha256);
        fields.put("coverAlt", content.coverAlt());
        fields.put("topics", frontmatter.topics().stream().map(TopicName::name).toList());
        fields.put("series", frontmatter.series());
        fields.put("seriesPosition", frontmatter.seriesPosition());
        fields.put("publishedAt", frontmatter.publishedAt().toString());
        fields.put(
                "updatedAt",
                frontmatter.updatedAt() == null ? null : frontmatter.updatedAt().toString());
        fields.put("draft", frontmatter.draft());
        fields.put("body", body);
        return sha256(json(fields));
    }

    /** SHA-256 of bytes as 64 lower-case hex digits. */
    public static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException missing) {
            throw new IllegalStateException("SHA-256 is not available", missing);
        }
    }

    private static String sha256(String text) {
        return sha256(text.getBytes(StandardCharsets.UTF_8));
    }

    static String json(Object value) {
        var out = new StringBuilder();
        write(out, value);
        return out.toString();
    }

    private static void write(StringBuilder out, Object value) {
        if (value == null) {
            out.append("null");
        } else if (value instanceof Boolean || value instanceof Integer) {
            out.append(value);
        } else if (value instanceof Map<?, ?> map) {
            out.append('{');
            var first = true;
            for (var entry : map.entrySet()) {
                if (!first) {
                    out.append(',');
                }
                first = false;
                write(out, String.valueOf(entry.getKey()));
                out.append(':');
                write(out, entry.getValue());
            }
            out.append('}');
        } else if (value instanceof List<?> list) {
            out.append('[');
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) {
                    out.append(',');
                }
                write(out, list.get(i));
            }
            out.append(']');
        } else {
            string(out, value.toString());
        }
    }

    private static void string(StringBuilder out, String text) {
        out.append('"');
        for (int i = 0; i < text.length(); i++) {
            var c = text.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }
}
