package com.edgefromzero.content.feed.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

class RssDocumentTest {

    private static final RssDocument.Channel CHANNEL = new RssDocument.Channel(
            "EdgeFromZero", "Build a trading system", "https://edgefromzero.dev/", "https://edgefromzero.dev/rss.xml");
    private static final Instant NEWER = Instant.parse("2026-12-01T09:05:07Z");
    private static final Instant OLDER = Instant.parse("2026-11-30T23:00:00Z");

    static Document parse(byte[] xml) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
    }

    static Element child(Element parent, String name) {
        var found = children(parent, name);
        assertThat(found).as(name).hasSize(1);
        return found.get(0);
    }

    static List<Element> children(Element parent, String name) {
        var result = new ArrayList<Element>();
        for (var node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element
                    && element.getNamespaceURI() == null
                    && element.getLocalName().equals(name)) {
                result.add(element);
            }
        }
        return result;
    }

    private static RssDocument.Item item(String title, String slug, Instant at, List<String> categories) {
        return new RssDocument.Item(
                title, "https://edgefromzero.dev/posts/" + slug + "/", at, "The excerpt of " + slug, categories);
    }

    @Test
    void write_twoItems_hasEveryRequiredElementOfRss20() throws Exception {
        var xml = RssDocument.write(
                CHANNEL,
                List.of(
                        item("Newer", "newer", NEWER, List.of("Python", "Risk")),
                        item("Older", "older", OLDER, List.of())));

        var rss = parse(xml).getDocumentElement();

        assertThat(rss.getLocalName()).isEqualTo("rss");
        assertThat(rss.getAttribute("version")).isEqualTo("2.0");
        var channel = child(rss, "channel");
        assertThat(child(channel, "title").getTextContent()).isEqualTo("EdgeFromZero");
        assertThat(child(channel, "link").getTextContent()).isEqualTo("https://edgefromzero.dev/");
        assertThat(child(channel, "description").getTextContent()).isEqualTo("Build a trading system");
        assertThat(child(channel, "language").getTextContent()).isEqualTo("en");
        assertThat(child(channel, "lastBuildDate").getTextContent()).isEqualTo("Tue, 01 Dec 2026 09:05:07 GMT");
        var self = channel.getElementsByTagNameNS(RssDocument.ATOM, "link");
        assertThat(self.getLength()).isEqualTo(1);
        var link = (Element) self.item(0);
        assertThat(link.getAttribute("href")).isEqualTo("https://edgefromzero.dev/rss.xml");
        assertThat(link.getAttribute("rel")).isEqualTo("self");
        assertThat(link.getAttribute("type")).isEqualTo("application/rss+xml");

        var items = children(channel, "item");
        assertThat(items).hasSize(2);
        var first = items.get(0);
        assertThat(child(first, "title").getTextContent()).isEqualTo("Newer");
        assertThat(child(first, "link").getTextContent()).isEqualTo("https://edgefromzero.dev/posts/newer/");
        var guid = child(first, "guid");
        assertThat(guid.getTextContent()).isEqualTo("https://edgefromzero.dev/posts/newer/");
        assertThat(guid.getAttribute("isPermaLink")).isEqualTo("true");
        assertThat(child(first, "pubDate").getTextContent()).isEqualTo("Tue, 01 Dec 2026 09:05:07 GMT");
        assertThat(child(first, "description").getTextContent()).isEqualTo("The excerpt of newer");
        assertThat(children(first, "category"))
                .extracting(Element::getTextContent)
                .containsExactly("Python", "Risk");
        assertThat(child(items.get(1), "pubDate").getTextContent()).isEqualTo("Mon, 30 Nov 2026 23:00:00 GMT");
        assertThat(children(items.get(1), "category")).isEmpty();
    }

    @Test
    void write_markupAndControlCharacters_staysWellFormedAndKeepsTheText() throws Exception {
        var title = "KeyError: a < b && c > \"d\"\u0001\u0008\u000B 'x' 🚀 \uD800";
        var xml = RssDocument.write(CHANNEL, List.of(item(title, "s", NEWER, List.of("R&D <1>"))));

        var item = child(child(parse(xml).getDocumentElement(), "channel"), "item");

        assertThat(child(item, "title").getTextContent()).isEqualTo("KeyError: a < b && c > \"d\" 'x' 🚀 ");
        assertThat(child(item, "category").getTextContent()).isEqualTo("R&D <1>");
        assertThat(new String(xml, StandardCharsets.UTF_8))
                .contains("a &lt; b &amp;&amp; c")
                .contains("R&amp;D &lt;1");
    }

    @Test
    void write_noItems_isAValidChannelWithoutItemsOrBuildDate() throws Exception {
        var xml = RssDocument.write(CHANNEL, List.of());

        var channel = child(parse(xml).getDocumentElement(), "channel");

        assertThat(child(channel, "title").getTextContent()).isEqualTo("EdgeFromZero");
        assertThat(child(channel, "link").getTextContent()).isEqualTo("https://edgefromzero.dev/");
        assertThat(child(channel, "description").getTextContent()).isEqualTo("Build a trading system");
        assertThat(children(channel, "item")).isEmpty();
        assertThat(children(channel, "lastBuildDate")).isEmpty();
    }

    @Test
    void write_document_declaresUtf8() {
        var xml = new String(RssDocument.write(CHANNEL, List.of()), StandardCharsets.UTF_8);

        assertThat(xml).startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?><rss version=\"2.0\"");
        assertThat(xml).contains("xmlns:atom=\"http://www.w3.org/2005/Atom\"");
    }

    @Test
    void clean_null_isEmpty() {
        assertThat(RssDocument.clean(null)).isEmpty();
        assertThat(RssDocument.clean("a\tb\nc\rd￾e￿")).isEqualTo("a\tb\nc\rde");
    }
}
