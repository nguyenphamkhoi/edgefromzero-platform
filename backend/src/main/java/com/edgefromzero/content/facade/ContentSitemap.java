package com.edgefromzero.content.facade;

import com.edgefromzero.common.sitemap.SitemapEntry;
import com.edgefromzero.common.sitemap.SitemapPage;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.lang.Nullable;

/**
 * The content module's public pages for {@code /sitemap.xml} (CMS-11, ADR 0014). Reads only; only Published Posts count,
 * so a Draft, In review, Scheduled or Unpublished Post is never listed and never moves a {@code lastModified}. A Post's
 * change time is its {@code updated_content_at}, else its {@code published_at}. The paged methods read by keyset on the
 * slug: pass {@code null} for the first page and the page's {@code next} for the following one; {@code limit} is 1 to
 * {@value SitemapPage#MAX_SIZE}.
 */
public interface ContentSitemap {

    /** The newest change time of the Published Posts (the home page and {@code /posts/}); empty without one. */
    Optional<Instant> newestPostChange();

    /** The newest change time of the Published Gotchas ({@code /gotchas/}); empty without one. */
    Optional<Instant> newestGotchaChange();

    /** {@code /about/}, {@code /privacy/} and {@code /terms/}, each with its {@code updated_at}, in that order. */
    List<SitemapEntry> sitePages();

    /** Published Posts {@code /posts/<slug>/} by slug, with their change time. */
    SitemapPage posts(@Nullable String after, int limit);

    /**
     * Every Series {@code /series/<slug>/} by slug (its page answers even while empty): the newest change time of its
     * Published Posts, else its creation time.
     */
    SitemapPage series(@Nullable String after, int limit);

    /** Topics with at least one Published Post {@code /topics/<slug>/} by slug: the newest change time of those Posts. */
    SitemapPage topics(@Nullable String after, int limit);
}
