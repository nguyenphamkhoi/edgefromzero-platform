package com.edgefromzero.content.sitepage.domain;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * A Site page (CMS-18): About, Privacy policy or Terms at a fixed slug. The three rows are seeded by the migration; a
 * page is only ever rewritten, never created, renamed or deleted, and a saved text is live at once (no draft).
 */
public record SitePage(UUID id, String slug, String title, String bodyHtml, long version, Instant updatedAt) {

    /** The fixed slugs in the order of the admin list and the footer. */
    public static final List<String> SLUGS = List.of("about", "privacy", "terms");

    public static final int TITLE_MAX = 100;

    public SitePage {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(slug, "slug");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(bodyHtml, "bodyHtml");
        Objects.requireNonNull(updatedAt, "updatedAt");
    }

    /**
     * The page with a new title (trimmed, 1–100 characters) and a body that is already the sanitizer's output.
     *
     * @throws SitePageRejectedException when the title is blank or too long
     */
    public SitePage rewrite(String newTitle, String cleanHtml, Instant at) {
        var trimmed = newTitle == null ? "" : newTitle.strip();
        if (trimmed.isEmpty()) {
            throw new SitePageRejectedException("title must not be blank.");
        }
        if (trimmed.length() > TITLE_MAX) {
            throw new SitePageRejectedException("title must be at most " + TITLE_MAX + " characters.");
        }
        return new SitePage(id, slug, trimmed, Objects.requireNonNull(cleanHtml, "cleanHtml"), version, at);
    }
}
