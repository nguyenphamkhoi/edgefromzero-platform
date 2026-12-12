package com.edgefromzero.forum.thread.application;

import java.util.UUID;

/** The Category a Thread belongs to, as a Thread list or page shows it. */
public record ThreadCategory(UUID id, String slug, String name, String colour, boolean qaMode) {}
