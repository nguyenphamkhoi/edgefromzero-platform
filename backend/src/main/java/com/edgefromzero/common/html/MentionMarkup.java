package com.edgefromzero.common.html;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Entities;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

/**
 * The {@code @handle} Mentions of a forum body that the FORUM policy of {@link HtmlSanitizer} has already cleaned (FRM-05).
 * Only HTML mechanics: which Member a handle names, and how many are linked, is the forum's decision.
 *
 * <p>A token is {@link #TOKEN} in a text node outside {@code code}, {@code pre} and {@code a}; an e-mail address is not
 * one (the {@code @} follows a word character). Links already in the body ({@code a[data-mention]}) are unwrapped to
 * their text first and read again, so a submitted link never decides who is mentioned.
 */
public final class MentionMarkup {

    /** A Mention token; group 1 is the handle as typed (matched in lower case). */
    public static final Pattern TOKEN = Pattern.compile("(?<![\\w@])@([A-Za-z0-9_]{3,20})\\b");

    private static final Set<String> SKIPPED = Set.of("code", "pre", "a");

    private MentionMarkup() {}

    /** The distinct handles (lower case) of the body's tokens, in document order. */
    public static List<String> handlesIn(String cleanHtml) {
        var handles = new LinkedHashSet<String>();
        for (var text : texts(unlinked(cleanHtml).body())) {
            var matcher = TOKEN.matcher(text.getWholeText());
            while (matcher.find()) {
                handles.add(matcher.group(1).toLowerCase(Locale.ROOT));
            }
        }
        return List.copyOf(handles);
    }

    /**
     * The body with every existing Mention link unwrapped and every token of {@code handles} (lower case) made a link
     * {@code <a data-mention="" href="/members/<handle>" rel="…">@<handle></a>}, exactly as the FORUM policy writes it,
     * so sanitizing the result again changes nothing. Tokens of other handles stay text.
     */
    public static SanitizedHtml link(String cleanHtml, Set<String> handles) {
        var document = unlinked(cleanHtml);
        if (!handles.isEmpty()) {
            for (var text : texts(document.body())) {
                link(text, handles);
            }
        }
        return new SanitizedHtml(document.body().html(), document.body().text());
    }

    /** The body parsed again with its Mention links unwrapped, so their text joins the text nodes around it. */
    private static Document unlinked(String cleanHtml) {
        var document = parse(cleanHtml == null ? "" : cleanHtml);
        var links = document.body().select("a[" + HtmlSanitizer.MENTION_ATTR + "]");
        if (links.isEmpty()) {
            return document;
        }
        links.forEach(Element::unwrap);
        return parse(document.body().html());
    }

    private static Document parse(String html) {
        var document = Jsoup.parseBodyFragment(html);
        document.outputSettings()
                .prettyPrint(false)
                .charset(StandardCharsets.UTF_8)
                .escapeMode(Entities.EscapeMode.base);
        return document;
    }

    private static List<TextNode> texts(Element element) {
        var texts = new ArrayList<TextNode>();
        collect(element, texts);
        return texts;
    }

    private static void collect(Element element, List<TextNode> texts) {
        for (var child : element.childNodes()) {
            if (child instanceof TextNode text) {
                texts.add(text);
            } else if (child instanceof Element inner && !SKIPPED.contains(inner.normalName())) {
                collect(inner, texts);
            }
        }
    }

    private static void link(TextNode text, Set<String> handles) {
        var whole = text.getWholeText();
        var matcher = TOKEN.matcher(whole);
        var parts = new ArrayList<Node>();
        var last = 0;
        while (matcher.find()) {
            var handle = matcher.group(1).toLowerCase(Locale.ROOT);
            if (!handles.contains(handle)) {
                continue;
            }
            if (matcher.start() > last) {
                parts.add(new TextNode(whole.substring(last, matcher.start())));
            }
            parts.add(new Element("a")
                    .attr(HtmlSanitizer.MENTION_ATTR, "")
                    .attr("href", "/members/" + handle)
                    .attr("rel", SanitizerPolicy.FORUM.linkRel())
                    .text("@" + handle));
            last = matcher.end();
        }
        if (parts.isEmpty()) {
            return;
        }
        if (last < whole.length()) {
            parts.add(new TextNode(whole.substring(last)));
        }
        for (var part : parts) {
            text.before(part);
        }
        text.remove();
    }
}
