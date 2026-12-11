package com.edgefromzero.notification.newsletterissue.domain;

import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Entities;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

/**
 * Turns an issue's sanitized body into what an email client can show (NTF-07): relative image and link addresses become
 * absolute from the site's public address, a YouTube placeholder becomes a plain link to the video, and nothing is
 * added that loads from elsewhere (no tracking pixel). Also gives the plain-text part, with each link's address after
 * its text.
 */
public final class EmailBody {

    private static final Pattern YOUTUBE_ID = Pattern.compile("[A-Za-z0-9_-]{11}");
    private static final String BLOCKS = "p, h2, h3, h4, li, blockquote, pre, tr, hr, div";

    private EmailBody() {}

    /** The HTML part; {@code siteUrl} without a trailing slash. */
    public static String html(String sanitizedHtml, String siteUrl) {
        var document = Jsoup.parseBodyFragment(sanitizedHtml);
        var body = document.body();
        for (var div : body.select("div[data-youtube-id]")) {
            var id = div.attr("data-youtube-id");
            if (!YOUTUBE_ID.matcher(id).matches()) {
                div.remove();
                continue;
            }
            var paragraph = new Element("p");
            paragraph.appendElement("a").attr("href", youtube(id)).text("Watch the video on YouTube");
            div.replaceWith(paragraph);
        }
        for (var img : body.select("img[src]")) {
            img.attr("src", absolute(img.attr("src"), siteUrl));
        }
        for (var link : body.select("a[href]")) {
            link.attr("href", absolute(link.attr("href"), siteUrl));
        }
        document.outputSettings().prettyPrint(false).escapeMode(Entities.EscapeMode.base);
        return body.html();
    }

    /** The plain-text part: one block per paragraph, a link as {@code text (address)}. */
    public static String text(String sanitizedHtml, String siteUrl) {
        var body = Jsoup.parseBodyFragment(html(sanitizedHtml, siteUrl)).body();
        var out = new StringBuilder();
        append(body, out);
        return out.toString()
                .replaceAll("[ \\t]+\\n", "\n")
                .replaceAll("\\n{3,}", "\n\n")
                .strip();
    }

    private static void append(Node node, StringBuilder out) {
        for (var child : node.childNodes()) {
            if (child instanceof TextNode text) {
                out.append(text.getWholeText());
            } else if (child instanceof Element element) {
                if (element.normalName().equals("br")) {
                    out.append('\n');
                    continue;
                }
                if (element.normalName().equals("img")) {
                    var alt = element.attr("alt");
                    if (!alt.isBlank()) {
                        out.append('[').append(alt).append(']');
                    }
                    continue;
                }
                var block = element.is(BLOCKS);
                if (block) {
                    out.append("\n\n");
                }
                if (element.normalName().equals("li")) {
                    out.append("- ");
                }
                append(element, out);
                if (element.normalName().equals("a")) {
                    var href = element.attr("href");
                    if (!href.isBlank() && !href.equals(element.text())) {
                        out.append(" (").append(href).append(')');
                    }
                }
                if (block) {
                    out.append("\n\n");
                }
            }
        }
    }

    private static String youtube(String id) {
        return "https://www.youtube.com/watch?v=" + id;
    }

    private static String absolute(String address, String siteUrl) {
        return address.startsWith("/") && !address.startsWith("//") ? siteUrl + address : address;
    }
}
