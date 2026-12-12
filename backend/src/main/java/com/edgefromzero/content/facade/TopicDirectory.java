package com.edgefromzero.content.facade;

import java.util.Optional;

/**
 * MIG-03 (ADR 0034): a Topic by its Slug, for the head tags of {@code /topics/<slug>/}. Reads only. A Topic is public
 * as its page is (CMS-05): every stored Topic answers, with or without Published Posts.
 */
public interface TopicDirectory {

    /** The Topic with {@code slug}, in one query; empty for an unknown Slug. */
    Optional<TopicEntry> findBySlug(String slug);

    /** A Topic: its Slug and its name (the first spelling stored). */
    record TopicEntry(String slug, String name) {}
}
