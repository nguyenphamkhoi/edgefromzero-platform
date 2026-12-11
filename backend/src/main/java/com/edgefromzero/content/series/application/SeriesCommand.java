package com.edgefromzero.content.series.application;

import org.springframework.lang.Nullable;

/** The fields of a Series as a request gives them; {@code slug} only at creation, null for the title's. */
public record SeriesCommand(String title, @Nullable String slug, String description, String status) {}
