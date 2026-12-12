package com.edgefromzero.content.importing.application;

import java.util.List;

/** The outcome of every Series of one request, in the request's order. */
public record SeriesImportResult(List<SeriesImportItem> items) {}
