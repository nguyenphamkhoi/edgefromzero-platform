package com.edgefromzero.app.seo;

import com.edgefromzero.admin.facade.SiteSettingKeys;
import com.edgefromzero.admin.facade.SiteSettings;
import com.edgefromzero.content.facade.PostDirectory;
import com.edgefromzero.content.facade.SeriesDirectory;
import com.edgefromzero.content.facade.SitePageDirectory;
import com.edgefromzero.content.facade.TopicDirectory;
import com.edgefromzero.forum.facade.ThreadDirectory;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

/**
 * OPS-12 (ADR 0013 as amended): decides what a shared Post or Thread URL answers. Reads only Published Posts and visible
 * Threads, through the content and forum facades; an unknown or not Published Post and an unknown or not visible Thread
 * get the same unchanged shell, so a Draft cannot be told from an unknown slug. Nothing about members is read.
 *
 * <p>MIG-03 (ADR 0034): the list and site pages of the old sitemap too, with the texts of {@link PageTexts}; a Series
 * without a Published Lesson and an unknown Series or Topic get the unchanged shell, not found.
 */
@Service
class PreviewPages {

    /** A Thread number: positive, at most 18 digits, so it always fits a {@code long}. */
    private static final Pattern NUMBER = Pattern.compile("[1-9][0-9]{0,17}");

    private final IndexHtmlTemplate template;
    private final PostDirectory posts;
    private final ThreadDirectory threads;
    private final SeriesDirectory series;
    private final TopicDirectory topics;
    private final SitePageDirectory sitePages;
    private final SiteSettings settings;
    private final String baseUrl;

    PreviewPages(
            IndexHtmlTemplate template,
            PostDirectory posts,
            ThreadDirectory threads,
            SeriesDirectory series,
            TopicDirectory topics,
            SitePageDirectory sitePages,
            SiteSettings settings,
            @Value("${platform.public-url}") String publicUrl) {
        this.template = template;
        this.posts = posts;
        this.threads = threads;
        this.series = series;
        this.topics = topics;
        this.sitePages = sitePages;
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

    /** The pages of the old sitemap whose texts are fixed (decision 14), with their canonical paths. */
    enum FixedPage {
        HOME("/"),
        POSTS("/posts/"),
        GOTCHAS("/gotchas/"),
        SUBSCRIBE("/subscribe/"),
        SEARCH("/search/"),
        FORUM("/forum");

        private final String path;

        FixedPage(String path) {
            this.path = path;
        }

        String path() {
            return path;
        }
    }

    /** A page of {@link FixedPage}: always found while the template is there. */
    Preview fixedPage(FixedPage page) {
        var siteName = siteName();
        return switch (page) {
            case HOME -> fixed(null, siteDescription(), page.path());
            case POSTS -> fixed(PageTexts.POSTS_TITLE, PageTexts.postsDescription(siteName), page.path());
            case GOTCHAS -> fixed(PageTexts.GOTCHAS_TITLE, PageTexts.GOTCHAS_DESCRIPTION, page.path());
            case SUBSCRIBE -> fixed(PageTexts.SUBSCRIBE_TITLE, PageTexts.SUBSCRIBE_DESCRIPTION, page.path());
            case SEARCH -> fixed(PageTexts.SEARCH_TITLE, PageTexts.SEARCH_DESCRIPTION, page.path());
            case FORUM -> fixed(PageTexts.FORUM_TITLE, PageTexts.FORUM_DESCRIPTION, page.path());
        };
    }

    /**
     * A Series with a Published Lesson: its title, its description (else the site's); an unknown Series or one without
     * a Published Lesson gives the shell, not found.
     */
    Preview seriesPage(String slug) {
        return found(series.findPublished(slug)
                .map(found -> new Text(
                        found.title(),
                        found.description().isBlank() ? siteDescription() : found.description(),
                        "/series/" + found.slug() + "/")));
    }

    /** A Topic: "Topic: <name>", "Posts about <name>."; an unknown Topic gives the shell, not found. */
    Preview topicPage(String slug) {
        return found(topics.findBySlug(slug)
                .map(found -> new Text(
                        PageTexts.topicTitle(found.name()),
                        PageTexts.topicDescription(found.name()),
                        "/topics/" + found.slug() + "/")));
    }

    /** A Site page ({@code about}, {@code privacy}, {@code terms}): its title, also as the description. */
    Preview sitePage(String slug) {
        return found(sitePages.findTitle(slug).map(title -> new Text(title, title, "/" + slug + "/")));
    }

    /** The title (null for the home page), description and canonical path of a page found. */
    private record Text(@Nullable String title, String description, String path) {}

    private Preview fixed(@Nullable String title, String description, String path) {
        return found(Optional.of(new Text(title, description, path)));
    }

    private Preview found(Optional<Text> text) {
        var shell = template.html();
        if (shell.isEmpty()) {
            return new Unavailable();
        }
        return text.<Preview>map(found -> new Page(
                        true,
                        OpenGraphTags.forPage(found.title(), found.description(), found.path(), siteName(), baseUrl)
                                .writeInto(shell.get())))
                .orElseGet(() -> new Page(false, shell.get()));
    }

    /**
     * The site description (ADM-05); its tagline when the description is empty, the site name when both are: a page
     * never gets an empty description.
     */
    private String siteDescription() {
        var description = settings.get(SiteSettingKeys.SITE_DESCRIPTION);
        if (!description.isBlank()) {
            return description;
        }
        var tagline = settings.get(SiteSettingKeys.SITE_TAGLINE);
        return tagline.isBlank() ? siteName() : tagline;
    }

    private String siteName() {
        return settings.get(SiteSettingKeys.SITE_NAME);
    }

    private static Optional<Long> parseNumber(String number) {
        return NUMBER.matcher(number).matches() ? Optional.of(Long.parseLong(number)) : Optional.empty();
    }
}
