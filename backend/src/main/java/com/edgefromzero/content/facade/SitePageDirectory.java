package com.edgefromzero.content.facade;

import java.util.Optional;

/**
 * MIG-03 (ADR 0034): the title of a Site page ({@code about}, {@code privacy}, {@code terms}; CMS-18), for the head
 * tags of {@code /about/}, {@code /privacy/} and {@code /terms/}. Reads only; every visitor reads Site pages.
 */
public interface SitePageDirectory {

    /** The title of the Site page with {@code slug}, in one query; empty for any other slug. */
    Optional<String> findTitle(String slug);
}
