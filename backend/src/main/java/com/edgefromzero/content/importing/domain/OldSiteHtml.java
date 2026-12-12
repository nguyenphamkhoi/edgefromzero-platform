package com.edgefromzero.content.importing.domain;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;

/**
 * Converts a built page of the old site into a Post body (decision 11 of the Phase 4 plan, ADR 0022): the first
 * {@code <article>} (else {@code <main>}); its header (the {@code h1}, dates, topic links), the table of contents, copy
 * buttons, heading anchor links, {@code script} and {@code style} dropped; Shiki {@code <pre>} blocks become
 * {@code <pre><code class="language-x">} with the code's plain text; a blockquote opening with {@code Note:},
 * {@code Warning:} or {@code Tip:} in bold becomes a callout {@code <div data-callout>} without the label; YouTube embeds
 * become the click-to-load placeholder {@code <div data-youtube-id>} (never an iframe); timestamp links stay; images are
 * re-pointed to their original's placeholder ({@link BundleImages.Image#placeholder()}); heading ids are dropped. The
 * result still goes through the HTML sanitizer, and {@link #removedBySanitizer} names what it took out.
 */
public final class OldSiteHtml {

    /** The longest built page accepted: 2 MB of characters (MIG-01 section 5). */
    public static final int MAX_LENGTH = 2 * 1024 * 1024;

    private static final Pattern LANGUAGE = Pattern.compile("[a-z0-9+#-]{1,30}");
    private static final Pattern LANGUAGE_CLASS = Pattern.compile("(?:^|\\s)language-([A-Za-z0-9+#-]{1,30})(?:\\s|$)");
    private static final Pattern YOUTUBE_ID = Pattern.compile("[A-Za-z0-9_-]{11}");
    private static final Pattern YOUTUBE_EMBED = Pattern.compile(
            "^(?:https?:)?//(?:www\\.)?youtube(?:-nocookie)?\\.com/embed/([A-Za-z0-9_-]{11})(?:[?#/].*)?$");
    private static final Map<String, String> CALLOUTS = Map.of("note", "note", "warning", "warning", "tip", "tip");
    /** Chrome of the old page: never content, dropped with what it holds. */
    private static final String CHROME = "header, h1, nav, footer, .toc, [data-toc], button, script, style, noscript,"
            + " template, svg, link, meta, source, a.heading-anchor, a.anchor, a[aria-hidden=true]";

    private OldSiteHtml() {}

    /** One image the body uses: its original and the alt text of its first use. */
    public record ImageUse(BundleImages.Image image, String alt) {}

    /** The converted body (before the sanitizer), the images it uses and what the conversion could not keep. */
    public record Converted(String html, List<ImageUse> images, List<String> warnings) {

        public Converted {
            images = List.copyOf(images);
            warnings = List.copyOf(warnings);
        }
    }

    public static Converted convert(String page, BundleImages images) {
        if (page == null || page.isBlank()) {
            throw new ImportRefusedException("The built page is empty.");
        }
        if (page.length() > MAX_LENGTH) {
            throw new ImportRefusedException("The built page is larger than 2 MB.");
        }
        var document = Jsoup.parse(page);
        var root = document.selectFirst("article");
        if (root == null) {
            root = document.selectFirst("main");
        }
        if (root == null) {
            throw new ImportRefusedException("The built page has no <article> or <main> element.");
        }
        var warnings = new ArrayList<String>();
        youtube(root);
        for (var heading : root.select("h2, h3, h4, h5, h6")) {
            heading.select("a[href^=#]").remove();
            heading.removeAttr("id");
        }
        root.select(CHROME).remove();
        code(root);
        callouts(root);
        var uses = images(root, images, warnings);
        for (var wrapper : root.select("div, span, section, picture")) {
            if (wrapper != root && !wrapper.hasAttr("data-callout") && !wrapper.hasAttr("data-youtube-id")) {
                wrapper.unwrap();
            }
        }
        document.outputSettings().prettyPrint(false);
        return new Converted(root.html().strip(), uses, warnings);
    }

    /**
     * What the sanitizer took out of {@code before} to give {@code after}: one warning per tag with its count, such as
     * {@code "The sanitizer removed <figure> ×2."}.
     */
    public static List<String> removedBySanitizer(String before, String after) {
        var lost = new TreeMap<String, Integer>();
        var kept = count(after);
        count(before).forEach((tag, number) -> {
            var difference = number - kept.getOrDefault(tag, 0);
            if (difference > 0) {
                lost.put(tag, difference);
            }
        });
        var warnings = new ArrayList<String>();
        lost.forEach((tag, number) -> warnings.add("The sanitizer removed <" + tag + "> ×" + number + "."));
        return warnings;
    }

    private static Map<String, Integer> count(String html) {
        var counts = new TreeMap<String, Integer>();
        for (var element : Jsoup.parseBodyFragment(html).body().getAllElements()) {
            if (!"body".equals(element.normalName())) {
                counts.merge(element.normalName(), 1, Integer::sum);
            }
        }
        return counts;
    }

    /** An element with {@code data-youtube-id}, a {@code lite-youtube[videoid]} or a YouTube embed iframe. */
    private static void youtube(Element root) {
        for (var element : root.select("[data-youtube-id], lite-youtube[videoid], iframe[src]")) {
            if (element.parent() == null) {
                continue; // inside an element replaced above
            }
            String id = null;
            if (element.hasAttr("data-youtube-id")) {
                id = element.attr("data-youtube-id");
            } else if ("lite-youtube".equals(element.normalName())) {
                id = element.attr("videoid");
            } else {
                var embed = YOUTUBE_EMBED.matcher(element.attr("src").strip());
                if (embed.matches()) {
                    id = embed.group(1);
                }
            }
            if (id != null && YOUTUBE_ID.matcher(id).matches()) {
                element.replaceWith(new Element("div").attr("data-youtube-id", id));
            }
        }
    }

    /** Shiki and plain blocks: {@code <pre><code class="language-x">} with the code's text and line breaks. */
    private static void code(Element root) {
        for (var pre : root.select("pre")) {
            if (pre.parent() == null) {
                continue;
            }
            var code = pre.selectFirst("code");
            var text = (code == null ? pre : code).wholeText();
            var language = language(pre, code);
            var replacement = new Element("pre");
            var newCode = replacement.appendElement("code");
            if (language != null) {
                newCode.attr("class", "language-" + language);
            }
            newCode.appendChild(new TextNode(text));
            pre.replaceWith(replacement);
        }
    }

    private static String language(Element pre, Element code) {
        var candidates = new ArrayList<String>();
        candidates.add(pre.attr("data-language"));
        if (code != null) {
            candidates.add(code.attr("data-language"));
            candidates.add(classLanguage(code));
        }
        candidates.add(classLanguage(pre));
        for (var candidate : candidates) {
            var value = candidate == null ? "" : candidate.strip().toLowerCase(Locale.ROOT);
            if (LANGUAGE.matcher(value).matches()) {
                return value;
            }
        }
        return null;
    }

    private static String classLanguage(Element element) {
        var matcher = LANGUAGE_CLASS.matcher(element.className());
        return matcher.find() ? matcher.group(1) : null;
    }

    /** A blockquote whose first paragraph opens with {@code <strong>Note:</strong>} (or {@code Warning:}, {@code Tip:}). */
    private static void callouts(Element root) {
        for (var quote : root.select("blockquote")) {
            var first = quote.firstElementChild();
            var holder = first != null && "p".equals(first.normalName()) ? first : quote;
            var strong = holder.firstElementChild();
            if (strong == null || !"strong".equals(strong.normalName()) || hasTextBefore(holder, strong)) {
                continue;
            }
            var label = strong.text().strip();
            var colonInside = label.endsWith(":");
            var word = (colonInside ? label.substring(0, label.length() - 1) : label)
                    .strip()
                    .toLowerCase(Locale.ROOT);
            var kind = CALLOUTS.get(word);
            var next = strong.nextSibling();
            if (kind == null) {
                continue;
            }
            if (!colonInside) {
                if (!(next instanceof TextNode text)
                        || !text.text().stripLeading().startsWith(":")) {
                    continue;
                }
                text.text(text.text().stripLeading().substring(1));
            }
            strong.remove();
            if (holder.childNodeSize() > 0 && holder.childNode(0) instanceof TextNode lead) {
                lead.text(lead.text().stripLeading());
            }
            var callout = new Element("div").attr("data-callout", kind);
            callout.insertChildren(0, quote.childNodesCopy());
            quote.replaceWith(callout);
        }
    }

    private static boolean hasTextBefore(Element holder, Element strong) {
        for (var node : holder.childNodes()) {
            if (node == strong) {
                return false;
            }
            if (!(node instanceof TextNode text) || !text.isBlank()) {
                return true;
            }
        }
        return false;
    }

    /** Every {@code <img>} re-pointed to its original's placeholder; an outside image is dropped with a warning. */
    private static List<ImageUse> images(Element root, BundleImages images, List<String> warnings) {
        var uses = new ArrayList<ImageUse>();
        var seen = new HashSet<String>();
        for (var img : root.select("img")) {
            var src = img.attr("src");
            var image = images.resolve(src);
            if (image == null) {
                warnings.add("An outside image (" + shorten(src) + ") was dropped: only bundled images are imported.");
                img.remove();
                continue;
            }
            var alt = img.attr("alt").strip();
            img.clearAttributes();
            img.attr("src", image.placeholder());
            img.attr("alt", alt);
            if (seen.add(image.sha256())) {
                uses.add(new ImageUse(image, alt));
            }
        }
        return uses;
    }

    private static String shorten(String value) {
        return value.length() <= 120 ? value : value.substring(0, 120) + "…";
    }
}
