package com.edgefromzero.app.seo;

import com.edgefromzero.common.sitemap.SitemapEntry;
import com.edgefromzero.common.sitemap.SitemapPage;
import com.edgefromzero.content.facade.ContentSitemap;
import com.edgefromzero.forum.facade.ForumSitemap;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * CMS-11 (ADR 0014): {@code /sitemap.xml}, a sitemaps.org 0.9 {@code urlset} written with the JDK's
 * {@link XMLStreamWriter} (no library), which escapes every {@code <loc>}. Every URL is absolute
 * ({@code platform.public-url}) and has a {@code <lastmod>} (UTC, whole seconds). The fixed pages come first, then the
 * Published Posts, the Series, the Topics with a Published Post and the forum Categories, then the visible Threads by
 * newest activity until {@code platform.seo.sitemap-max-urls} URLs (at most 50 000, the sitemaps.org limit). The facades
 * are read in pages of at most {@value SitemapPage#MAX_SIZE}, each written before the next is read. Only the content and
 * forum facades are used, so drafts and hidden Threads never reach the file.
 */
@Component
class SitemapWriter {

    static final String NAMESPACE = "http://www.sitemaps.org/schemas/sitemap/0.9";

    /** The sitemaps.org limit of URLs in one file. */
    static final int LIMIT = 50_000;

    private static final DateTimeFormatter LASTMOD = DateTimeFormatter.ISO_INSTANT;

    private final ContentSitemap content;
    private final ForumSitemap forum;
    private final String publicUrl;
    private final int maxUrls;

    /**
     * The change time of a fixed page with nothing behind it in the database ({@code /subscribe/}, or an empty blog or
     * forum): the start of this instance, which serves the SPA build that page comes from.
     */
    private final Instant startedAt;

    SitemapWriter(
            ContentSitemap content,
            ForumSitemap forum,
            Clock clock,
            @Value("${platform.public-url}") String publicUrl,
            @Value("${platform.seo.sitemap-max-urls}") int maxUrls) {
        if (maxUrls < 1 || maxUrls > LIMIT) {
            throw new IllegalArgumentException(
                    "platform.seo.sitemap-max-urls must be 1 to " + LIMIT + ", not " + maxUrls);
        }
        this.content = content;
        this.forum = forum;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
        this.maxUrls = maxUrls;
        this.startedAt = clock.instant();
    }

    /** The absolute URL of {@code /sitemap.xml}, as robots and the old address name it. */
    String sitemapUrl() {
        return publicUrl + "/sitemap.xml";
    }

    /** The UTF-8 document. */
    byte[] write() {
        var out = new ByteArrayOutputStream();
        write(out);
        return out.toByteArray();
    }

    /** Writes the document to {@code out}, page by page. */
    void write(OutputStream out) {
        try {
            var xml = XMLOutputFactory.newDefaultFactory().createXMLStreamWriter(out, StandardCharsets.UTF_8.name());
            xml.writeStartDocument(StandardCharsets.UTF_8.name(), "1.0");
            xml.writeStartElement("urlset");
            xml.writeDefaultNamespace(NAMESPACE);
            var urls = new Urlset(xml);
            fixedPages(urls);
            pages(urls, content::posts);
            pages(urls, content::series);
            pages(urls, content::topics);
            pages(urls, forum::categories);
            pages(urls, forum::threads);
            xml.writeEndElement();
            xml.writeEndDocument();
            xml.close();
        } catch (XMLStreamException e) {
            throw new IllegalStateException("The sitemap could not be written.", e);
        }
    }

    private void fixedPages(Urlset urls) throws XMLStreamException {
        var newestPost = content.newestPostChange();
        urls.add(new SitemapEntry("/", or(newestPost)));
        urls.add(new SitemapEntry("/posts/", or(newestPost)));
        urls.add(new SitemapEntry("/gotchas/", or(content.newestGotchaChange())));
        for (var page : content.sitePages()) {
            urls.add(page);
        }
        urls.add(new SitemapEntry("/subscribe/", startedAt));
        urls.add(new SitemapEntry("/forum", or(forum.newestActivity())));
    }

    private Instant or(Optional<Instant> changed) {
        return changed.orElse(startedAt);
    }

    private static void pages(Urlset urls, PageSource source) throws XMLStreamException {
        String after = null;
        do {
            var remaining = urls.remaining();
            if (remaining == 0) {
                return;
            }
            var page = source.page(after, Math.min(SitemapPage.MAX_SIZE, remaining));
            for (var entry : page.entries()) {
                urls.add(entry);
            }
            after = page.next();
        } while (after != null);
    }

    /** One paged facade method. */
    @FunctionalInterface
    private interface PageSource {
        SitemapPage page(@Nullable String after, int limit);
    }

    /** The {@code <url>} elements written so far, up to the cap. */
    private final class Urlset {

        private final XMLStreamWriter xml;
        private int count;

        Urlset(XMLStreamWriter xml) {
            this.xml = xml;
        }

        int remaining() {
            return maxUrls - count;
        }

        void add(SitemapEntry entry) throws XMLStreamException {
            if (count >= maxUrls) {
                return;
            }
            xml.writeStartElement("url");
            text("loc", publicUrl + entry.path());
            text("lastmod", LASTMOD.format(entry.lastModified().truncatedTo(ChronoUnit.SECONDS)));
            xml.writeEndElement();
            count++;
        }

        private void text(String element, String value) throws XMLStreamException {
            xml.writeStartElement(element);
            xml.writeCharacters(value);
            xml.writeEndElement();
        }
    }
}
