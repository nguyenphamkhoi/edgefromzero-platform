package com.edgefromzero.common.sitemap;

import java.util.List;
import org.springframework.lang.Nullable;

/**
 * One keyset page of sitemap entries (CMS-11).
 *
 * @param entries the page's entries, in the facade's order
 * @param next the cursor of the following page, passed back as {@code after}; null after the last page
 */
public record SitemapPage(
        List<SitemapEntry> entries, @Nullable String next) {

    /** At most {@value} entries per page, so the sitemap writer streams. */
    public static final int MAX_SIZE = 1000;

    public SitemapPage {
        entries = List.copyOf(entries);
    }

    /**
     * The page of {@code entries} read with {@code limit}: a full page has a next cursor ({@code lastKey} of its last
     * entry), a shorter one is the last.
     */
    public static SitemapPage of(List<SitemapEntry> entries, int limit, @Nullable String lastKey) {
        return new SitemapPage(entries, entries.size() < limit ? null : lastKey);
    }

    /** {@code limit} checked against 1 to {@value #MAX_SIZE}. */
    public static int checkLimit(int limit) {
        if (limit < 1 || limit > MAX_SIZE) {
            throw new IllegalArgumentException("A sitemap page holds 1 to " + MAX_SIZE + " entries, not " + limit);
        }
        return limit;
    }
}
