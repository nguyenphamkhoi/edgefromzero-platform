package com.edgefromzero.content.series.api;

import jakarta.validation.constraints.Min;

/** Where the Post goes in the Series, from 1; a position above the count puts it last. */
public record PlaceLessonRequest(@Min(1) int position) {}
