package com.edgefromzero.forum.readtracking.application;

/**
 * The first Unread Reply of a Thread for a logged-in Member: its {@code number} and the 0-based {@code page} of 20 Replies
 * of the reply list that holds it (deleted placeholders count, hidden Replies do not).
 */
public record FirstUnread(int number, int page) {}
