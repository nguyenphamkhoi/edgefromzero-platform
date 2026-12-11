package com.edgefromzero.content.topic.domain;

import com.edgefromzero.content.post.domain.Slugs;

/**
 * A Topic's address (CMS-05): the old blog's {@code topicSlug} rule ({@link Slugs#of}) cut to the 50 characters of
 * {@code content.topics.slug}, never ending in {@code -}. Empty when the name has no letter or digit of
 * {@code [a-z0-9]}.
 */
public final class TopicSlug {

    /** The longest Topic slug ({@code content.topics.slug}). */
    public static final int MAX = 50;

    private TopicSlug() {}

    public static String of(String name) {
        var slug = Slugs.of(name);
        // A name of at most 50 characters can still give a longer slug: lower-casing a few letters makes them longer.
        return slug.length() <= MAX ? slug : Slugs.of(slug.substring(0, MAX));
    }
}
