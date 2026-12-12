package com.edgefromzero.journal.weeklyreview.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.lang.Nullable;

/** The request bodies of Weekly reviews (JRN-11). */
final class WeeklyReviewRequests {

    private WeeklyReviewRequests() {}

    /** Creates the review of an ended ISO week by hand. */
    record CreateWeeklyReviewRequest(
            @NotNull @Schema(example = "2026-W50") String isoWeek) {}

    /**
     * The notes and the focus for the next week (plain text, at most 4 000 characters each after trimming; blank is
     * none), whether the review is completed, and the {@code version} that was read.
     */
    record UpdateWeeklyReviewRequest(
            @Nullable @Size(max = 4000) String notes,
            @Nullable @Size(max = 4000) String focusNextWeek,
            @NotNull Boolean completed,
            @NotNull Long version) {}

    /** The {@code version} that was read, for Recompute. */
    record RecomputeWeeklyReviewRequest(@NotNull Long version) {}
}
