package com.edgefromzero.content.series.application;

import com.edgefromzero.content.post.domain.PostStatus;
import java.util.UUID;

/** A Lesson in the staff view: its position from 1 and its Post, any status. */
public record SeriesLessonView(int position, UUID postId, String slug, String title, PostStatus status) {}
