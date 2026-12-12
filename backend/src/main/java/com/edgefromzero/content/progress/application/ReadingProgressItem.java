package com.edgefromzero.content.progress.application;

import java.time.Instant;
import java.util.UUID;

/** One Published Post the Member has read (CMS-14): its id, its Slug and when it was first marked read. */
public record ReadingProgressItem(UUID postId, String postSlug, Instant readAt) {}
