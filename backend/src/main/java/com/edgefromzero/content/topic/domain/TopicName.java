package com.edgefromzero.content.topic.domain;

import com.edgefromzero.content.post.domain.PostRejectedException;
import com.edgefromzero.content.post.domain.Slugs;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * A Topic as a Post names it (Phase 2 decision 15): the trimmed name, at most 50 characters, and its slug by the old
 * blog's rule. Two names with one slug are one Topic; a name whose slug is empty is refused.
 */
public record TopicName(String name, String slug) {

    public static final int NAME_MAX = 50;
    public static final int MIN_PER_POST = 1;
    public static final int MAX_PER_POST = 5;

    public static TopicName of(String raw) {
        var name = raw == null ? "" : raw.strip().replaceAll("\\s+", " ");
        if (name.isEmpty() || name.codePointCount(0, name.length()) > NAME_MAX) {
            throw new PostRejectedException("A topic must be 1 to 50 characters.");
        }
        var slug = Slugs.of(name);
        if (slug.length() > NAME_MAX) {
            slug = Slugs.of(slug.substring(0, NAME_MAX)); // lower-casing a few letters makes them longer
        }
        if (slug.isEmpty()) {
            throw new PostRejectedException("A topic needs at least one letter or digit (a-z, 0-9).");
        }
        return new TopicName(name, slug);
    }

    /** The Topics of one Post: 1 to 5 after names with one slug are merged (the first spelling wins), in order. */
    public static List<TopicName> forPost(List<String> raw) {
        var bySlug = new LinkedHashMap<String, TopicName>();
        for (var name : raw == null ? List.<String>of() : raw) {
            var topic = of(name);
            bySlug.putIfAbsent(topic.slug(), topic);
        }
        if (bySlug.size() < MIN_PER_POST || bySlug.size() > MAX_PER_POST) {
            throw new PostRejectedException("A post needs 1 to 5 topics.");
        }
        return new ArrayList<>(bySlug.values());
    }
}
