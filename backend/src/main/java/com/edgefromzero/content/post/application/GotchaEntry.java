package com.edgefromzero.content.post.application;

import java.time.Instant;

/**
 * A Published Gotcha in the Gotchas list (CMS-05): titled with its {@code errorText}, quoted verbatim and shown as plain
 * text, never with the Post's title.
 */
public record GotchaEntry(String slug, String errorText, String excerpt, Instant publishedAt) {}
