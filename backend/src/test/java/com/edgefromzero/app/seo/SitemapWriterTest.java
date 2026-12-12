package com.edgefromzero.app.seo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.sitemap.SitemapEntry;
import com.edgefromzero.common.sitemap.SitemapPage;
import com.edgefromzero.content.facade.ContentSitemap;
import com.edgefromzero.forum.facade.ForumSitemap;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.springframework.lang.Nullable;
import org.w3c.dom.Element;

/** {@link SitemapWriter} over fake facades: namespace, absolute and escaped URLs, lastmod, order, paging and the cap. */
class SitemapWriterTest {

    private static final Instant STARTED = Instant.parse("2026-12-11T08:00:00.123456Z");
    private static final Instant T1 = Instant.parse("2026-12-01T10:15:30.987654Z");
    private static final Instant T2 = Instant.parse("2026-12-02T11:00:00Z");
    private static final String BASE = "https://edge.test";

    private final FakeContent content = new FakeContent();
    private final FakeForum forum = new FakeForum();

    private SitemapWriter writer(String publicUrl, int maxUrls) {
        return new SitemapWriter(content, forum, Clock.fixed(STARTED, ZoneOffset.UTC), publicUrl, maxUrls);
    }

    private static List<Element> urls(byte[] xml) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        var document = factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
        var root = document.getDocumentElement();
        assertThat(root.getLocalName()).isEqualTo("urlset");
        assertThat(root.getNamespaceURI()).isEqualTo(SitemapWriter.NAMESPACE);
        var nodes = root.getElementsByTagNameNS(SitemapWriter.NAMESPACE, "url");
        var result = new ArrayList<Element>();
        for (var i = 0; i < nodes.getLength(); i++) {
            result.add((Element) nodes.item(i));
        }
        return result;
    }

    private static String child(Element url, String name) {
        return url.getElementsByTagNameNS(SitemapWriter.NAMESPACE, name).item(0).getTextContent();
    }

    private static List<String> locs(byte[] xml) throws Exception {
        return urls(xml).stream().map(url -> child(url, "loc")).toList();
    }

    private static List<SitemapEntry> entries(String prefix, int count) {
        return IntStream.range(0, count)
                .mapToObj(i -> new SitemapEntry(prefix + "%05d".formatted(i) + "/", T1))
                .toList();
    }

    @Test
    void write_everySource_listsTheFixedPagesFirstThenEachSourceInOrder() throws Exception {
        content.newestPost = Optional.of(T2);
        content.newestGotcha = Optional.of(T1);
        content.sitePages = List.of(new SitemapEntry("/about/", T1), new SitemapEntry("/terms/", T2));
        content.posts = List.of(new SitemapEntry("/posts/a-post/", T2));
        content.series = List.of(new SitemapEntry("/series/a-series/", T1));
        content.topics = List.of(new SitemapEntry("/topics/a-topic/", T1));
        forum.newest = Optional.of(T2);
        forum.categories = List.of(new SitemapEntry("/forum/c/general", T2));
        forum.threads = List.of(new SitemapEntry("/forum/t/7/a-thread", T2));

        var xml = writer(BASE + "/", SitemapWriter.LIMIT).write();

        assertThat(new String(xml, StandardCharsets.UTF_8)).startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>");
        assertThat(locs(xml))
                .containsExactly(
                        BASE + "/",
                        BASE + "/posts/",
                        BASE + "/gotchas/",
                        BASE + "/about/",
                        BASE + "/terms/",
                        BASE + "/subscribe/",
                        BASE + "/forum",
                        BASE + "/posts/a-post/",
                        BASE + "/series/a-series/",
                        BASE + "/topics/a-topic/",
                        BASE + "/forum/c/general",
                        BASE + "/forum/t/7/a-thread");
    }

    @Test
    void write_lastmod_isUtcInWholeSecondsAndTheStartForPagesWithoutData() throws Exception {
        content.newestPost = Optional.of(T1);
        content.posts = List.of(new SitemapEntry("/posts/a-post/", T1));

        var urls = urls(writer(BASE, SitemapWriter.LIMIT).write());

        assertThat(urls).allSatisfy(url -> assertThat(child(url, "lastmod")).isNotBlank());
        assertThat(child(urls.get(0), "lastmod")).isEqualTo("2026-12-01T10:15:30Z");
        assertThat(child(urls.get(2), "loc")).isEqualTo(BASE + "/gotchas/");
        assertThat(child(urls.get(2), "lastmod")).isEqualTo("2026-12-11T08:00:00Z");
        assertThat(child(urls.get(3), "loc")).isEqualTo(BASE + "/subscribe/");
        assertThat(child(urls.get(3), "lastmod")).isEqualTo("2026-12-11T08:00:00Z");
        assertThat(child(urls.get(4), "loc")).isEqualTo(BASE + "/forum");
        assertThat(child(urls.get(4), "lastmod")).isEqualTo("2026-12-11T08:00:00Z");
    }

    @Test
    void write_markupInTheUrl_isEscaped() throws Exception {
        content.posts = List.of(new SitemapEntry("/posts/a<b>&c/", T1));

        var xml = writer("https://edge.test/?a=1&b=2", SitemapWriter.LIMIT).write();

        var text = new String(xml, StandardCharsets.UTF_8);
        assertThat(text).contains("<loc>https://edge.test/?a=1&amp;b=2/posts/a&lt;b&gt;&amp;c/</loc>");
        assertThat(locs(xml)).contains("https://edge.test/?a=1&b=2/posts/a<b>&c/");
    }

    @Test
    void write_capOfTen_fillsWithTheFirstSourcesAndAsksTheThreadsForNothing() throws Exception {
        content.sitePages = List.of(
                new SitemapEntry("/about/", T1), new SitemapEntry("/privacy/", T1), new SitemapEntry("/terms/", T1));
        content.posts = entries("/posts/p", 5);
        forum.threads = entries("/forum/t/", 5);

        var locs = locs(writer(BASE, 10).write());

        assertThat(locs).hasSize(10);
        assertThat(locs.subList(8, 10)).containsExactly(BASE + "/posts/p00000/", BASE + "/posts/p00001/");
        assertThat(content.limits).containsExactly(2);
        assertThat(forum.threadCalls).isZero();
    }

    @Test
    void write_threadsAfterTheOtherSources_stopAtTheCap() throws Exception {
        forum.threads = entries("/forum/t/", 30);

        var locs = locs(writer(BASE, 20).write());

        assertThat(locs).hasSize(20);
        assertThat(locs.getLast()).isEqualTo(BASE + "/forum/t/00014/");
        assertThat(forum.threadLimits).containsExactly(15);
    }

    @Test
    void write_moreThanOnePage_readsPagesOfAtMostAThousandUntilTheLast() throws Exception {
        content.posts = entries("/posts/p", 2_500);

        var locs = locs(writer(BASE, SitemapWriter.LIMIT).write());

        assertThat(locs).hasSize(5 + 2_500);
        assertThat(locs).doesNotHaveDuplicates();
        assertThat(content.limits).containsExactly(1000, 1000, 1000);
    }

    @Test
    void write_emptyFacades_listsTheFixedPagesOnly() throws Exception {
        var locs = locs(writer(BASE, SitemapWriter.LIMIT).write());

        assertThat(locs)
                .containsExactly(
                        BASE + "/", BASE + "/posts/", BASE + "/gotchas/", BASE + "/subscribe/", BASE + "/forum");
    }

    @Test
    void new_capOutOfRange_isRefused() {
        assertThatThrownBy(() -> writer(BASE, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> writer(BASE, SitemapWriter.LIMIT + 1)).isInstanceOf(IllegalArgumentException.class);
    }

    /** Pages a list by its index as the cursor, as the keyset facades page by their key. */
    private static SitemapPage page(List<SitemapEntry> all, @Nullable String after, int limit) {
        SitemapPage.checkLimit(limit);
        var from = after == null ? 0 : Integer.parseInt(after) + 1;
        var to = Math.min(all.size(), from + limit);
        var entries = from >= all.size() ? List.<SitemapEntry>of() : all.subList(from, to);
        return SitemapPage.of(entries, limit, entries.isEmpty() ? null : String.valueOf(to - 1));
    }

    private static final class FakeContent implements ContentSitemap {

        Optional<Instant> newestPost = Optional.empty();
        Optional<Instant> newestGotcha = Optional.empty();
        List<SitemapEntry> sitePages = List.of();
        List<SitemapEntry> posts = List.of();
        List<SitemapEntry> series = List.of();
        List<SitemapEntry> topics = List.of();
        final List<Integer> limits = new ArrayList<>();

        @Override
        public Optional<Instant> newestPostChange() {
            return newestPost;
        }

        @Override
        public Optional<Instant> newestGotchaChange() {
            return newestGotcha;
        }

        @Override
        public List<SitemapEntry> sitePages() {
            return sitePages;
        }

        @Override
        public SitemapPage posts(@Nullable String after, int limit) {
            limits.add(limit);
            return page(posts, after, limit);
        }

        @Override
        public SitemapPage series(@Nullable String after, int limit) {
            return page(series, after, limit);
        }

        @Override
        public SitemapPage topics(@Nullable String after, int limit) {
            return page(topics, after, limit);
        }
    }

    private static final class FakeForum implements ForumSitemap {

        Optional<Instant> newest = Optional.empty();
        List<SitemapEntry> categories = List.of();
        List<SitemapEntry> threads = List.of();
        int threadCalls;
        final List<Integer> threadLimits = new ArrayList<>();

        @Override
        public Optional<Instant> newestActivity() {
            return newest;
        }

        @Override
        public SitemapPage categories(@Nullable String after, int limit) {
            return page(categories, after, limit);
        }

        @Override
        public SitemapPage threads(@Nullable String after, int limit) {
            threadCalls++;
            threadLimits.add(limit);
            return page(threads, after, limit);
        }
    }
}
