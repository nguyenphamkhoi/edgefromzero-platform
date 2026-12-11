package com.edgefromzero.forum.category.application;

import java.time.Instant;

/** The Category's most recently active visible Thread (filled by FRM-03). */
public record LatestThread(long number, String slug, String title, Instant lastReplyAt) {}
