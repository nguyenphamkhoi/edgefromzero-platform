package com.edgefromzero.content.feed.domain;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

/**
 * CMS-10 (ADR 0014): the RSS 2.0 document of the feed, written with the JDK's {@link XMLStreamWriter} (no library).
 * The writer escapes the text; characters that XML 1.0 does not allow are removed first, so any title still gives a
 * well-formed document.
 */
public final class RssDocument {

    static final String ATOM = "http://www.w3.org/2005/Atom";

    /** RFC 822 dates as RSS 2.0 asks, always in UTC: {@code Tue, 01 Dec 2026 10:00:00 GMT}. */
    static final DateTimeFormatter RFC_822 = DateTimeFormatter.ofPattern(
                    "EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.ENGLISH)
            .withZone(ZoneOffset.UTC);

    /** The channel: the site's name and description and its absolute home and feed URLs. */
    public record Channel(String title, String description, String homeUrl, String feedUrl) {}

    /** One Published Post: the display title, its absolute URL, the publication time, the excerpt and Topic names. */
    public record Item(String title, String url, Instant publishedAt, String description, List<String> categories) {}

    private RssDocument() {}

    /** The UTF-8 document; {@code items} newest first, its first item's date is the {@code lastBuildDate}. */
    public static byte[] write(Channel channel, List<Item> items) {
        var out = new ByteArrayOutputStream();
        try {
            var xml = XMLOutputFactory.newDefaultFactory().createXMLStreamWriter(out, StandardCharsets.UTF_8.name());
            xml.writeStartDocument(StandardCharsets.UTF_8.name(), "1.0");
            xml.writeStartElement("rss");
            xml.writeAttribute("version", "2.0");
            xml.writeNamespace("atom", ATOM);
            xml.writeStartElement("channel");
            text(xml, "title", channel.title());
            text(xml, "link", channel.homeUrl());
            text(xml, "description", channel.description());
            text(xml, "language", "en");
            if (!items.isEmpty()) {
                text(xml, "lastBuildDate", RFC_822.format(items.get(0).publishedAt()));
            }
            xml.writeEmptyElement("atom", "link", ATOM);
            xml.writeAttribute("href", clean(channel.feedUrl()));
            xml.writeAttribute("rel", "self");
            xml.writeAttribute("type", "application/rss+xml");
            for (var item : items) {
                item(xml, item);
            }
            xml.writeEndElement();
            xml.writeEndElement();
            xml.writeEndDocument();
            xml.close();
        } catch (XMLStreamException e) {
            throw new IllegalStateException("The RSS document could not be written.", e);
        }
        return out.toByteArray();
    }

    private static void item(XMLStreamWriter xml, Item item) throws XMLStreamException {
        xml.writeStartElement("item");
        text(xml, "title", item.title());
        text(xml, "link", item.url());
        xml.writeStartElement("guid");
        xml.writeAttribute("isPermaLink", "true");
        xml.writeCharacters(clean(item.url()));
        xml.writeEndElement();
        text(xml, "pubDate", RFC_822.format(item.publishedAt()));
        text(xml, "description", item.description());
        for (var category : item.categories()) {
            text(xml, "category", category);
        }
        xml.writeEndElement();
    }

    private static void text(XMLStreamWriter xml, String element, String value) throws XMLStreamException {
        xml.writeStartElement(element);
        xml.writeCharacters(clean(value));
        xml.writeEndElement();
    }

    /**
     * {@code value} without the characters XML 1.0 does not allow (control characters other than tab, line feed and
     * carriage return, lone surrogates, U+FFFE and U+FFFF); null becomes empty.
     */
    static String clean(String value) {
        if (value == null) {
            return "";
        }
        var result = new StringBuilder(value.length());
        value.codePoints().filter(RssDocument::allowed).forEach(result::appendCodePoint);
        return result.toString();
    }

    private static boolean allowed(int c) {
        return c == 0x9
                || c == 0xA
                || c == 0xD
                || (c >= 0x20 && c <= 0xD7FF)
                || (c >= 0xE000 && c <= 0xFFFD)
                || (c >= 0x10000 && c <= 0x10FFFF);
    }
}
