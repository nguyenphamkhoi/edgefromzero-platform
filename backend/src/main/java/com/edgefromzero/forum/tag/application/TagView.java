package com.edgefromzero.forum.tag.application;

import java.util.UUID;

/** A Tag in the public list and in the staff answers: {@code threadCount} counts its visible Threads. */
public record TagView(UUID id, String slug, String name, long threadCount) {}
