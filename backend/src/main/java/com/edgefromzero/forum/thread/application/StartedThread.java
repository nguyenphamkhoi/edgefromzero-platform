package com.edgefromzero.forum.thread.application;

/**
 * A new Thread's key and Slug, for {@code /forum/t/<number>/<slug>}; {@code pending} is true when it waits for a
 * Moderator's approval (FRM-14) and only its author sees it until then.
 */
public record StartedThread(long number, String slug, boolean pending) {}
