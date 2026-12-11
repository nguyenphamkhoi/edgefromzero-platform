package com.edgefromzero.forum.antispam.application;

/** An uploaded Forum image: its storage {@code key} ({@code public/forum/…}) and public {@code url} ({@code /media/forum/…}). */
public record ForumImageView(String key, String url) {}
