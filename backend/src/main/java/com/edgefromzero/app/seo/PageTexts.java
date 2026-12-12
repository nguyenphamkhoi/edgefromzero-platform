package com.edgefromzero.app.seo;

/**
 * MIG-03 (Phase 4 decision 14, ADR 0034): the titles and descriptions the head tags give the list and site pages of the
 * old sitemap. One class on purpose: the first real comparison against the old site (WAITING_ON_USER W18) may change a
 * text, and it changes here only. A title is the page's own; {@link OpenGraphTags} adds {@code " · <site name>"} for
 * {@code <title>}. Titles match the SPA's {@code usePageTitle} texts, so a page reads the same before and after the
 * SPA boots.
 */
final class PageTexts {

    static final String POSTS_TITLE = "All posts";
    static final String GOTCHAS_TITLE = "Gotchas";
    static final String GOTCHAS_DESCRIPTION = "Error messages explained, one per post.";
    static final String SUBSCRIBE_TITLE = "Subscribe to the newsletter";
    static final String SUBSCRIBE_DESCRIPTION = "New posts by email. Every email has a link to unsubscribe.";
    static final String SEARCH_TITLE = "Search";
    static final String SEARCH_DESCRIPTION = "Search every published post and forum thread.";
    static final String FORUM_TITLE = "Forum";
    static final String FORUM_DESCRIPTION = "Questions, answers and discussions about building a trading system.";

    private PageTexts() {}

    /** The description of {@code /posts/}. */
    static String postsDescription(String siteName) {
        return "All posts on " + siteName + ".";
    }

    /** The title of {@code /topics/<slug>/}. */
    static String topicTitle(String topicName) {
        return "Topic: " + topicName;
    }

    /** The description of {@code /topics/<slug>/}. */
    static String topicDescription(String topicName) {
        return "Posts about " + topicName + ".";
    }
}
