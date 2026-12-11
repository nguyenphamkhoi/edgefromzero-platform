package com.edgefromzero.content.post.application;

import java.util.Optional;
import java.util.UUID;

/**
 * CMS-04: "lesson n of m" for the public Post page. Implemented by the Series feature, so the Post reads need nothing
 * else of it. Counts and numbers Published Lessons only.
 */
public interface SeriesNavigation {

    /** The navigation of a Published Post; empty when it is a Lesson of no Series. */
    Optional<PostSeriesNav> navigationOf(UUID postId);
}
