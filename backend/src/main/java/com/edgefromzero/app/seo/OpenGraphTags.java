package com.edgefromzero.app.seo;

import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.content.facade.PostDirectory.PublishedPost;
import com.edgefromzero.forum.facade.ThreadDirectory.ThreadSummary;
import java.util.regex.Pattern;
import org.springframework.lang.Nullable;

/**
 * OPS-12 (ADR 0013): the Open Graph tags of one shared page (its Share preview) and the writer that puts them into the SPA's
 * {@code index.html}. The build's {@code <title>} and {@code <meta name="description">} are replaced (inserted when the
 * build has none); the Open Graph and Twitter tags are inserted before {@code </head>}; every other byte stays as it
 * was, so the SPA boots as usual. Every value is HTML-escaped ({@code & < > " '}), which is the whole defence against
 * markup in a title or a description.
 *
 * <p>MIG-03 (ADR 0034): every page also gets {@code <link rel="canonical">} with {@link #url} (an existing one in the
 * build is replaced), and the list and site pages of the old sitemap are written with {@link #forPage}.
 *
 * @param title the page's own title (the display title of a Post, a Thread's title), the {@code og:title}
 * @param documentTitle the text of {@code <title>}: {@code "<title> · <site name>"}, the site name alone for the home
 *     page
 * @param description one line of text
 * @param imageUrl absolute URL of the cover or of the site's default image
 * @param imageAlt the cover's alt text; null for the default image
 * @param url the canonical absolute URL of the page ({@code og:url} and the canonical link)
 * @param type the {@code og:type}: {@value #TYPE} for a Post or a Thread, {@value #WEBSITE} for every other page
 * @param siteName the site name setting (ADM-05)
 */
record OpenGraphTags(
        String title,
        String documentTitle,
        String description,
        String imageUrl,
        @Nullable String imageAlt,
        String url,
        String type,
        String siteName) {

    /** The longest Thread description, the {@code …} included. */
    static final int DESCRIPTION_MAX = 160;

    static final String DEFAULT_IMAGE = "/og-default.png";
    static final String TYPE = "article";
    static final String WEBSITE = "website";
    static final String TITLE_SEPARATOR = " · ";
    static final String TWITTER_CARD = "summary_large_image";

    private static final String GOTCHA = "gotcha";
    private static final String ELLIPSIS = "…";
    private static final Pattern TITLE =
            Pattern.compile("<title\\b[^>]*>.*?</title\\s*>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern DESCRIPTION =
            Pattern.compile("<meta\\s[^>]*name\\s*=\\s*[\"']description[\"'][^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern CANONICAL =
            Pattern.compile("<link\\s[^>]*rel\\s*=\\s*[\"']canonical[\"'][^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern HEAD_END = Pattern.compile("</head\\s*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern WHITESPACE = Pattern.compile("[\\s\\u00A0\\u2028\\u2029]+");

    /** An article page (a Post, a Thread): {@code <title>} is {@code "<title> · <site name>"}. */
    OpenGraphTags(
            String title, String description, String imageUrl, @Nullable String imageAlt, String url, String siteName) {
        this(title, title + TITLE_SEPARATOR + siteName, description, imageUrl, imageAlt, url, TYPE, siteName);
    }

    /**
     * MIG-03: a list or site page of the old sitemap with the default image and {@code og:type} {@value #WEBSITE}; the
     * description has its white space collapsed, uncut (a Series description may be longer than a Post's excerpt).
     *
     * @param title the page's own title; {@code null} for the home page, whose title is the site name alone
     * @param path the canonical path, starting with {@code /}
     * @param baseUrl {@code platform.public-url} without a trailing slash
     */
    static OpenGraphTags forPage(
            @Nullable String title, String description, String path, String siteName, String baseUrl) {
        return new OpenGraphTags(
                title == null ? siteName : title,
                title == null ? siteName : title + TITLE_SEPARATOR + siteName,
                collapse(description),
                baseUrl + DEFAULT_IMAGE,
                null,
                baseUrl + path,
                WEBSITE,
                siteName);
    }

    /**
     * A Published Post: its display title (the Error text of a Gotcha), its excerpt, its cover as
     * {@code <base>/media/…} or the default image, and {@code <base>/posts/<slug>/}.
     *
     * @param baseUrl {@code platform.public-url} without a trailing slash
     */
    static OpenGraphTags forPost(PublishedPost post, String siteName, String baseUrl) {
        var title = GOTCHA.equals(post.kind()) && post.errorText() != null ? post.errorText() : post.title();
        var cover = post.coverKey();
        return new OpenGraphTags(
                title,
                oneLine(post.excerpt(), title),
                baseUrl + (cover == null ? DEFAULT_IMAGE : new StorageKey(cover).publicUrl()),
                cover == null ? null : blankToNull(post.coverAlt()),
                baseUrl + "/posts/" + post.slug() + "/",
                siteName);
    }

    /**
     * A visible Thread: its title, the first post's text on one line cut at {@value #DESCRIPTION_MAX} characters, the
     * default image and {@code <base>/forum/t/<number>/<slug>}. Nothing about the author.
     *
     * @param baseUrl {@code platform.public-url} without a trailing slash
     */
    static OpenGraphTags forThread(ThreadSummary thread, String siteName, String baseUrl) {
        return new OpenGraphTags(
                thread.title(),
                oneLine(thread.excerpt(), thread.title()),
                baseUrl + DEFAULT_IMAGE,
                null,
                baseUrl + "/forum/t/" + thread.number() + "/" + thread.slug(),
                siteName);
    }

    /**
     * {@code text} with every run of white space collapsed to one space and cut at {@value #DESCRIPTION_MAX}
     * characters (code points), the last one {@code …}; {@code fallback} when the text is blank.
     */
    static String oneLine(@Nullable String text, String fallback) {
        var line = collapse(text);
        if (line.isEmpty()) {
            return fallback;
        }
        if (line.codePointCount(0, line.length()) <= DESCRIPTION_MAX) {
            return line;
        }
        var end = line.offsetByCodePoints(0, DESCRIPTION_MAX - 1);
        return line.substring(0, end).stripTrailing() + ELLIPSIS;
    }

    /** {@code text} with every run of white space collapsed to one space, stripped; empty for null. */
    static String collapse(@Nullable String text) {
        return text == null ? "" : WHITESPACE.matcher(text).replaceAll(" ").strip();
    }

    /** {@code value} safe inside text and inside a quoted attribute. */
    static String escape(String value) {
        var out = new StringBuilder(value.length() + 16);
        for (var i = 0; i < value.length(); i++) {
            var c = value.charAt(i);
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#39;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    /**
     * {@code html} with these tags: the {@code <title>}, the description meta and the canonical link of its head replaced
     * (or inserted), the other tags inserted before {@code </head>}. The rest of the text is unchanged.
     *
     * @throws IllegalArgumentException when {@code html} has no {@code </head>}
     */
    String writeInto(String html) {
        var headEnd = headEnd(html);
        if (headEnd < 0) {
            throw new IllegalArgumentException("The template has no </head>");
        }
        var head = html.substring(0, headEnd);
        var inserted = new StringBuilder();

        var titleElement = "<title>" + escape(documentTitle) + "</title>";
        var titleMatch = TITLE.matcher(head);
        if (titleMatch.find()) {
            head = head.substring(0, titleMatch.start()) + titleElement + head.substring(titleMatch.end());
        } else {
            append(inserted, titleElement);
        }
        var descriptionMeta = meta("name", "description", description);
        var described = DESCRIPTION.matcher(head);
        if (described.find()) {
            head = head.substring(0, described.start()) + descriptionMeta + head.substring(described.end());
        } else {
            append(inserted, descriptionMeta);
        }

        append(inserted, meta("property", "og:title", title));
        append(inserted, meta("property", "og:description", description));
        append(inserted, meta("property", "og:image", imageUrl));
        if (imageAlt != null) {
            append(inserted, meta("property", "og:image:alt", imageAlt));
        }
        append(inserted, meta("property", "og:url", url));
        append(inserted, meta("property", "og:type", type));
        append(inserted, meta("property", "og:site_name", siteName));
        append(inserted, meta("name", "twitter:card", TWITTER_CARD));
        var canonicalLink = "<link rel=\"canonical\" href=\"" + escape(url) + "\" />";
        var canonical = CANONICAL.matcher(head);
        if (canonical.find()) {
            head = head.substring(0, canonical.start()) + canonicalLink + head.substring(canonical.end());
        } else {
            append(inserted, canonicalLink);
        }
        return head + inserted + html.substring(headEnd);
    }

    /** Where the first {@code </head>} starts, or -1. */
    static int headEnd(String html) {
        var match = HEAD_END.matcher(html);
        return match.find() ? match.start() : -1;
    }

    private static void append(StringBuilder inserted, String tag) {
        inserted.append(tag).append("\n  ");
    }

    private static String meta(String attribute, String name, String content) {
        return "<meta " + attribute + "=\"" + name + "\" content=\"" + escape(content) + "\" />";
    }

    @Nullable
    private static String blankToNull(@Nullable String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
