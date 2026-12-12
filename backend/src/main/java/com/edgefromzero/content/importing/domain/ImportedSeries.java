package com.edgefromzero.content.importing.domain;

import com.edgefromzero.content.series.domain.Series;
import com.edgefromzero.content.series.domain.SeriesRejectedException;
import com.edgefromzero.content.series.domain.SeriesStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * One {@code content/series/<slug>.yaml} of the old site (decision 12 of the Phase 4 plan): {@code title},
 * {@code description}, {@code status} {@code ongoing} or {@code completed} (default {@code ongoing}), checked by CMS-04's
 * rules; a broken field refuses the Series naming it, an unknown key is a warning.
 */
public record ImportedSeries(
        String slug, String title, String description, SeriesStatus status, List<String> warnings) {

    /** The longest Series file accepted. */
    public static final int MAX_LENGTH = 20_000;

    private static final Set<String> KNOWN = Set.of("title", "description", "status");

    public ImportedSeries {
        warnings = List.copyOf(warnings);
    }

    public static ImportedSeries parse(String slug, String yaml) {
        try {
            Series.checkedSlug(slug == null ? "" : slug);
        } catch (SeriesRejectedException rejected) {
            throw new ImportRefusedException("slug: " + rejected.getMessage());
        }
        if (yaml != null && yaml.length() > MAX_LENGTH) {
            throw new ImportRefusedException("The series file is longer than 20000 characters.");
        }
        Map<String, Object> map = SafeYaml.mapping(yaml, "The series file");
        var warnings = new ArrayList<String>();
        for (var key : map.keySet()) {
            if (!KNOWN.contains(key)) {
                warnings.add("Unknown series key '" + key + "' is ignored.");
            }
        }
        var status = text(map, "status");
        try {
            // Series' own constructor checks the title and description as CMS-04 does.
            var checked = Series.create(
                    new UUID(0L, 0L),
                    slug,
                    text(map, "title"),
                    text(map, "description"),
                    status == null ? SeriesStatus.ONGOING : SeriesStatus.of(status),
                    Instant.EPOCH);
            return new ImportedSeries(slug, checked.title(), checked.description(), checked.status(), warnings);
        } catch (SeriesRejectedException rejected) {
            throw new ImportRefusedException(rejected.getMessage());
        }
    }

    private static String text(Map<String, Object> map, String key) {
        var value = map.get(key);
        if (value instanceof Map<?, ?> || value instanceof List<?>) {
            throw new ImportRefusedException(key + " must be text.");
        }
        return value == null ? null : String.valueOf(value);
    }
}
