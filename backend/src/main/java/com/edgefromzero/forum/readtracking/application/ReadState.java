package com.edgefromzero.forum.readtracking.application;

import org.springframework.lang.Nullable;

/**
 * A logged-in Member's Read position on a Thread of a list: {@code lastReadNumber} null when they never opened it, and
 * the number of Unread Replies (shown, not deleted, numbered above the position; all of them when never opened).
 */
public record ReadState(@Nullable Integer lastReadNumber, int unreadCount) {}
