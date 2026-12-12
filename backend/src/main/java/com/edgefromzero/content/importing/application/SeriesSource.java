package com.edgefromzero.content.importing.application;

/** One Series of the Import bundle: its Slug (the file name) and the YAML text of {@code content/series/<slug>.yaml}. */
public record SeriesSource(String slug, String yaml) {}
