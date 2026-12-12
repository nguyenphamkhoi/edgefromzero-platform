package com.edgefromzero.content.importing.application;

import com.edgefromzero.content.importing.domain.ImportOutcome;
import java.util.List;

/** The outcome for one Series: {@code CREATED}, {@code UPDATED}, {@code UNCHANGED} or {@code REFUSED} with its reasons. */
public record SeriesImportItem(String slug, ImportOutcome outcome, List<String> reasons, List<String> warnings) {}
