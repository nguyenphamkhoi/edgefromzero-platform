package com.edgefromzero.content.importing.application;

/** A Topic of an imported Post with its Slug, to compare with the old site's topic pages. */
public record ImportedTopic(String name, String slug) {}
