package com.edgefromzero.forum.history.application;

import java.util.List;

/** One page of a post's revisions, newest first: {@code page} from 0, {@code size} 1–50. */
public record ForumRevisionPage(List<ForumRevisionView> items, int page, int size, long total) {}
