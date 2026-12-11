package com.edgefromzero.forum.facade;

import com.edgefromzero.common.sitemap.SitemapPage;
import java.time.Instant;
import java.util.Optional;
import org.springframework.lang.Nullable;

/**
 * The forum's public pages for {@code /sitemap.xml} (CMS-11, ADR 0014). Reads only; only visible, not deleted Threads
 * count, so a hidden, pending-approval or deleted Thread is never listed and never moves a {@code lastModified}. A
 * Thread's activity is its {@code last_reply_at} (its creation time until the first Reply). Pass {@code null} for the
 * first page and the page's {@code next} for the following one; {@code limit} is 1 to {@value SitemapPage#MAX_SIZE}.
 */
public interface ForumSitemap {

    /** The newest activity of the visible Threads ({@code /forum}); empty without one. */
    Optional<Instant> newestActivity();

    /**
     * Every Category {@code /forum/c/<slug>} by slug: the newest activity of its visible Threads, else the Category's
     * {@code updated_at}.
     */
    SitemapPage categories(@Nullable String after, int limit);

    /** Visible Threads {@code /forum/t/<number>/<slug>}, newest activity first (then the higher number). */
    SitemapPage threads(@Nullable String after, int limit);
}
