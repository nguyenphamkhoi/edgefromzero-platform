package com.edgefromzero.content.importing.api;

import com.edgefromzero.content.importing.application.SeriesSource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** {@code POST /api/v1/admin/content/import/series}: the bundle's Series, at most 200; a dry run stores nothing. */
record ImportSeriesRequest(
        boolean dryRun, @NotNull @Size(max = 200) List<@Valid @NotNull SeriesFile> series) {

    /** One {@code content/series/<slug>.yaml}: the Slug and the YAML text (at most 20 000 characters). */
    record SeriesFile(
            @NotNull @Size(max = 80) String slug,
            @NotNull @Size(max = 20_000) String yaml) {}

    List<SeriesSource> toSources() {
        return series.stream()
                .map(entry -> new SeriesSource(entry.slug(), entry.yaml()))
                .toList();
    }
}
