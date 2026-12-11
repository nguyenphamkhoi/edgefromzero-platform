package com.edgefromzero.forum.discussion.domain;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The first post of a Discussion thread (CMS-08, Phase 2 decision 18): the blog post's excerpt as text, then a link to
 * the post's address {@code /posts/<slug>/}. Built here as HTML; the caller passes it through the FORUM policy of the
 * sanitizer. A slug change rewrites the link only, so a moderator's edit of the text around it stays.
 */
public final class DiscussionPost {

    /** The text of the link to the post. */
    public static final String LINK_TEXT = "Read the post";

    /** A Post's Slug (Phase 2 decision 15's rule). */
    private static final Pattern SLUG = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");

    /** The link to a Post in stored first-post HTML. */
    private static final Pattern POST_LINK = Pattern.compile("href=\"/posts/[a-z0-9]+(?:-[a-z0-9]+)*/\"");

    private DiscussionPost() {}

    /** The post's address, with the trailing slash of every old blog path (Phase 2 decision 16). */
    public static String postPath(String slug) {
        if (slug == null || !SLUG.matcher(slug).matches()) {
            throw new IllegalArgumentException("Not a post slug: " + slug);
        }
        return "/posts/" + slug + "/";
    }

    /** The first post: the excerpt as one escaped paragraph, then the link to the post. */
    public static String firstPostHtml(String excerpt, String slug) {
        return "<p>" + escape(excerpt == null ? "" : excerpt.strip()) + "</p><p><a href=\"" + postPath(slug) + "\">"
                + LINK_TEXT + "</a></p>";
    }

    /**
     * The first post with every link to a post pointing at {@code slug}; empty when it holds no such link or already
     * points there (a replay changes nothing).
     */
    public static Optional<String> relinked(String html, String slug) {
        var target = "href=\"" + postPath(slug) + "\"";
        var links = POST_LINK.matcher(html);
        var changed = false;
        var result = new StringBuilder();
        while (links.find()) {
            changed |= !links.group().equals(target);
            links.appendReplacement(result, Matcher.quoteReplacement(target));
        }
        links.appendTail(result);
        return changed ? Optional.of(result.toString()) : Optional.empty();
    }

    private static String escape(String text) {
        var out = new StringBuilder(text.length());
        for (var i = 0; i < text.length(); i++) {
            var c = text.charAt(i);
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }
}
