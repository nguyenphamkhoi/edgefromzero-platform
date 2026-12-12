package com.edgefromzero.content.sitepage.application;

import com.edgefromzero.content.sitepage.domain.SitePage;
import java.util.List;
import java.util.Optional;

/** Persistence of Site pages ({@code content.site_pages}). */
public interface SitePageStore {

    /** Every Site page in the order of {@link SitePage#SLUGS}. */
    List<SitePage> findAll();

    Optional<SitePage> findBySlug(String slug);

    /**
     * Writes the title and body when the stored version is still {@code page.version()}, and raises it by one.
     *
     * @return false when another save won (the version moved on)
     */
    boolean update(SitePage page, String actor);
}
