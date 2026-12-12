package com.edgefromzero.app.search;

import com.edgefromzero.common.search.SnippetSegment;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import org.springframework.lang.Nullable;

/**
 * The answer of the site search (CMS-09): the trimmed query and the sections the scope asked for; a section the scope
 * left out is absent from the JSON.
 */
public record SiteSearchResult(
        String q,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable SearchPostSection posts,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable SearchThreadSection threads) {

    /** The Published Posts that matched: one page of them and the number of all. */
    public record SearchPostSection(List<SearchPostHit> items, long total) {}

    /** The visible Threads that matched: one page of them and the number of all. */
    public record SearchThreadSection(List<SearchThreadHit> items, long total) {}

    /** A Post at {@code /posts/<slug>/}; {@code displayTitle} is a Gotcha's Error text, the title otherwise. */
    public record SearchPostHit(
            String slug,
            String displayTitle,

            @Schema(allowableValues = {"article", "show-notes", "gotcha"})
            String kind,

            String excerpt,
            Instant publishedAt,
            List<SnippetSegment> snippet) {}

    /** A Thread at {@code /forum/t/<number>/<slug>}; {@code tags} by name (FRM-02). */
    public record SearchThreadHit(
            long number,
            String slug,
            String title,
            String categorySlug,
            String categoryName,
            int replyCount,
            boolean solved,
            Instant lastReplyAt,
            List<SnippetSegment> snippet,
            List<SearchThreadTag> tags) {}

    /** A Tag of a Thread hit, at {@code /forum/tag/<slug>} (FRM-02). */
    public record SearchThreadTag(String slug, String name) {}
}
