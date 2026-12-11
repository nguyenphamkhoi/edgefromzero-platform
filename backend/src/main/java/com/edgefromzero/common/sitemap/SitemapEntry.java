package com.edgefromzero.common.sitemap;

import java.time.Instant;

/**
 * One URL of {@code /sitemap.xml} (CMS-11, ADR 0014), as the content and forum sitemap facades give it.
 *
 * @param path a path of this site, starting with {@code /} (the public URL is added by the writer)
 * @param lastModified when the page's content last changed
 */
public record SitemapEntry(String path, Instant lastModified) {}
