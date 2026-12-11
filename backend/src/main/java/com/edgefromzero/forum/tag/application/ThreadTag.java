package com.edgefromzero.forum.tag.application;

/** A Tag as a Thread list item and the Thread page show it, linking to {@code /forum/tag/<slug>}. */
public record ThreadTag(String slug, String name) {}
