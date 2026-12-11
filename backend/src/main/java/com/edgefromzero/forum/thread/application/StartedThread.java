package com.edgefromzero.forum.thread.application;

/** A new Thread's key and Slug, for {@code /forum/t/<number>/<slug>}. */
public record StartedThread(long number, String slug) {}
