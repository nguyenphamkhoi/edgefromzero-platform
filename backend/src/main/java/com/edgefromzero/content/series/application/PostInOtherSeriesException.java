package com.edgefromzero.content.series.application;

/** Thrown by the store when {@code series_lessons_post_uq} refused a Lesson: the Post is a Lesson elsewhere. */
public class PostInOtherSeriesException extends RuntimeException {

    public PostInOtherSeriesException(Throwable cause) {
        super("The post is a lesson of another series", cause);
    }
}
