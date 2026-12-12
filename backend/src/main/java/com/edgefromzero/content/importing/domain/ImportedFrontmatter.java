package com.edgefromzero.content.importing.domain;

import com.edgefromzero.content.post.domain.PostContent;
import com.edgefromzero.content.post.domain.PostRejectedException;
import com.edgefromzero.content.series.domain.Series;
import com.edgefromzero.content.series.domain.SeriesRejectedException;
import com.edgefromzero.content.topic.domain.TopicName;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The frontmatter of an old post mapped by decision 8 of the Phase 4 plan: {@code title}; {@code description} (the
 * Excerpt); {@code publishedAt} (aliases {@code pubDate}, {@code date}); {@code updatedAt} ({@code updatedDate});
 * {@code kind}; {@code topics}; {@code series} and {@code seriesPosition}; {@code youtubeId}; {@code repoRef};
 * {@code errorText}; {@code cover} (a path, or {@code {src, alt}}) with {@code coverAlt}; {@code draft}. A date without a
 * time is midnight UTC. A missing or invalid value refuses the post naming the field (CMS-01's rules); an unknown key is
 * a warning. {@code content} holds the checked fields with the cover's path in place of its storage key.
 */
public record ImportedFrontmatter(
        PostContent content,
        List<TopicName> topics,
        String series,
        Integer seriesPosition,
        Instant publishedAt,
        Instant updatedAt,
        boolean draft,
        List<String> warnings) {

    /** The longest frontmatter text accepted (MIG-01 section 5). */
    public static final int MAX_LENGTH = 20_000;

    private static final Set<String> KNOWN = Set.of(
            "title",
            "description",
            "publishedAt",
            "pubDate",
            "date",
            "updatedAt",
            "updatedDate",
            "kind",
            "topics",
            "series",
            "seriesPosition",
            "youtubeId",
            "repoRef",
            "errorText",
            "cover",
            "coverAlt",
            "draft");

    public ImportedFrontmatter {
        topics = List.copyOf(topics);
        warnings = List.copyOf(warnings);
    }

    /** The cover's path as the frontmatter wrote it (a path in the post folder or root-relative), or null. */
    public String coverPath() {
        return content.coverKey();
    }

    public static ImportedFrontmatter parse(String text) {
        if (text != null && text.length() > MAX_LENGTH) {
            throw new ImportRefusedException("frontmatter is longer than 20000 characters.");
        }
        var map = SafeYaml.mapping(text, "frontmatter");
        var warnings = new ArrayList<String>();
        for (var key : map.keySet()) {
            if (!KNOWN.contains(key)) {
                warnings.add("Unknown frontmatter key '" + key + "' is ignored.");
            }
        }
        var title = text(map, "title");
        var excerpt = text(map, "description");
        var kind = text(map, "kind");
        if (title == null) {
            throw missing("title");
        }
        if (excerpt == null) {
            throw missing("description");
        }
        if (kind == null) {
            throw missing("kind");
        }
        var publishedAt = date(map, "publishedAt", "pubDate", "date");
        if (publishedAt == null) {
            throw missing("publishedAt (or pubDate, date)");
        }
        var updatedAt = date(map, "updatedAt", "updatedDate");
        String coverPath = null;
        var coverAlt = text(map, "coverAlt");
        var cover = map.get("cover");
        if (cover instanceof Map<?, ?> coverMap) {
            coverPath = strip(coverMap.get("src") == null ? null : String.valueOf(coverMap.get("src")));
            var alt = coverMap.get("alt");
            if (alt != null && coverAlt == null) {
                coverAlt = strip(String.valueOf(alt));
            }
            if (coverPath == null) {
                throw invalid("cover", "cover.src is missing.");
            }
        } else if (cover != null) {
            coverPath = text(map, "cover");
        }
        PostContent content;
        try {
            content = PostContent.of(
                    title,
                    excerpt,
                    kind,
                    text(map, "errorText"),
                    text(map, "youtubeId"),
                    text(map, "repoRef"),
                    coverPath,
                    coverAlt);
        } catch (PostRejectedException rejected) {
            throw new ImportRefusedException("frontmatter: " + rejected.getMessage());
        }
        if (content.errorText() == null && map.get("errorText") != null) {
            warnings.add("errorText is ignored: only a gotcha has one."); // CMS-01 clears it for another Kind
        }
        List<TopicName> topics;
        try {
            topics = TopicName.forPost(topicNames(map.get("topics")));
        } catch (PostRejectedException rejected) {
            throw new ImportRefusedException("frontmatter topics: " + rejected.getMessage());
        }
        var series = text(map, "series");
        Integer position = null;
        if (series != null) {
            try {
                Series.checkedSlug(series);
            } catch (SeriesRejectedException rejected) {
                throw invalid("series", "series must be the Slug of a Series (content/series/<slug>.yaml).");
            }
            position = position(map.get("seriesPosition"));
        } else if (map.get("seriesPosition") != null) {
            warnings.add("seriesPosition is ignored: the post names no series.");
        }
        return new ImportedFrontmatter(
                content, topics, series, position, publishedAt, updatedAt, bool(map.get("draft")), warnings);
    }

    private static List<String> topicNames(Object value) {
        if (value == null) {
            return List.of();
        }
        if (value instanceof List<?> list) {
            var names = new ArrayList<String>();
            for (var item : list) {
                if (item instanceof Map<?, ?> || item instanceof List<?>) {
                    throw invalid("topics", "topics must be a list of names.");
                }
                names.add(item == null ? "" : String.valueOf(item));
            }
            return names;
        }
        if (value instanceof Map<?, ?>) {
            throw invalid("topics", "topics must be a list of names.");
        }
        return List.of(String.valueOf(value));
    }

    private static Integer position(Object value) {
        if (value == null) {
            throw missing("seriesPosition");
        }
        if (value instanceof Integer number && number >= 1) {
            return number;
        }
        throw invalid("seriesPosition", "seriesPosition must be a whole number of 1 or more.");
    }

    private static boolean bool(Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof Boolean flag) {
            return flag;
        }
        throw invalid("draft", "draft must be true or false.");
    }

    /** The first present key's value as an instant: a YAML timestamp, or an ISO date, date-time or offset date-time. */
    private static Instant date(Map<String, Object> map, String... keys) {
        for (var key : keys) {
            var value = map.get(key);
            if (value == null) {
                continue;
            }
            if (value instanceof Date date) {
                return date.toInstant();
            }
            if (value instanceof String text) {
                return parseDate(key, text.strip());
            }
            throw invalid(key, key + " must be a date such as 2024-03-01.");
        }
        return null;
    }

    private static Instant parseDate(String key, String text) {
        try {
            if (text.length() == 10) {
                return LocalDate.parse(text).atStartOfDay(ZoneOffset.UTC).toInstant();
            }
            try {
                return OffsetDateTime.parse(text).toInstant();
            } catch (DateTimeParseException noOffset) {
                return LocalDateTime.parse(text).toInstant(ZoneOffset.UTC);
            }
        } catch (DateTimeParseException broken) {
            throw invalid(key, key + " must be a date such as 2024-03-01.");
        }
    }

    private static String text(Map<String, Object> map, String key) {
        var value = map.get(key);
        if (value instanceof Map<?, ?> || value instanceof List<?>) {
            throw invalid(key, key + " must be text.");
        }
        return value == null ? null : strip(String.valueOf(value));
    }

    private static String strip(String value) {
        if (value == null) {
            return null;
        }
        var stripped = value.strip();
        return stripped.isEmpty() ? null : stripped;
    }

    private static ImportRefusedException missing(String field) {
        return new ImportRefusedException("frontmatter: " + field + " is missing.");
    }

    private static ImportRefusedException invalid(String field, String message) {
        return new ImportRefusedException("frontmatter " + field + ": " + message);
    }
}
