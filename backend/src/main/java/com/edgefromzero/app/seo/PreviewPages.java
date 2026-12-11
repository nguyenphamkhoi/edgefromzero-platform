package com.edgefromzero.app.seo;

import com.edgefromzero.admin.facade.SiteSettingKeys;
import com.edgefromzero.admin.facade.SiteSettings;
import com.edgefromzero.content.facade.PostDirectory;
import com.edgefromzero.forum.facade.ThreadDirectory;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * OPS-12 (ADR 0013 as amended): decides what a shared Post or Thread URL answers. Reads only Published Posts and visible
 * Threads, through the content and forum facades; an unknown or not Published Post and an unknown or not visible Thread
 * get the same unchanged shell, so a Draft cannot be told from an unknown slug. Nothing about members is read.
 */
@Service
class PreviewPages {

    /** A Thread number: positive, at most 18 digits, so it always fits a {@code long}. */
    private static final Pattern NUMBER = Pattern.compile("[1-9][0-9]{0,17}");

    private final IndexHtmlTemplate template;
    private final PostDirectory posts;
    private final ThreadDirectory threads;
    private final SiteSettings settings;
    private final String baseUrl;

    PreviewPages(
            IndexHtmlTemplate template,
            PostDirectory posts,
            ThreadDirectory threads,
            SiteSettings settings,
            @Value("${platform.public-url}") String publicUrl) {
        this.template = template;
        this.posts = posts;
        this.threads = threads;
        this.settings = settings;
        this.baseUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    /** What a page request answers. */
    sealed interface Preview permits Page, Moved, Unavailable {}

    /** The shell with the tags ({@code found}), or the unchanged shell for a page that does not exist. */
    record Page(boolean found, String html) implements Preview {}

    /** A permanent move to {@code path}, always a path of this site. */
    record Moved(String path) implements Preview {}

    /** The template could not be read at start-up. */
    record Unavailable() implements Preview {}

    /**
     * A Published Post with {@code slug} gives its page; else a Redirect from {@code /posts/<slug>/} to a Published Post
     * moves there; else the shell, not found.
     */
    Preview postPage(String slug) {
        var shell = template.html();
        if (shell.isEmpty()) {
            return new Unavailable();
        }
        var post = posts.findPublishedBySlug(slug);
        if (post.isPresent()) {
            return new Page(
                    true, OpenGraphTags.forPost(post.get(), siteName(), baseUrl).writeInto(shell.get()));
        }
        return posts.resolveRedirect("/posts/" + slug + "/")
                .<Preview>map(Moved::new)
                .orElseGet(() -> new Page(false, shell.get()));
    }

    /**
     * The number is the key: a visible Thread gives its page when {@code slug} is its own, else moves to
     * {@code /forum/t/<number>/<slug>}; an unknown, hidden, pending or deleted Thread, or a number that is not one, gives
     * the shell, not found.
     */
    Preview threadPage(String number, String slug) {
        var shell = template.html();
        if (shell.isEmpty()) {
            return new Unavailable();
        }
        var thread = parseNumber(number).flatMap(threads::byNumber);
        if (thread.isEmpty()) {
            return new Page(false, shell.get());
        }
        var found = thread.get();
        if (!found.slug().equals(slug)) {
            return new Moved("/forum/t/" + found.number() + "/" + found.slug());
        }
        return new Page(
                true, OpenGraphTags.forThread(found, siteName(), baseUrl).writeInto(shell.get()));
    }

    private String siteName() {
        return settings.get(SiteSettingKeys.SITE_NAME);
    }

    private static Optional<Long> parseNumber(String number) {
        return NUMBER.matcher(number).matches() ? Optional.of(Long.parseLong(number)) : Optional.empty();
    }
}
