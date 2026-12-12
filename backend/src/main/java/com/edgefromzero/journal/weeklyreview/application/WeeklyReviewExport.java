package com.edgefromzero.journal.weeklyreview.application;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The Weekly reviews part of the owner's data export (decision 32), newest week first. */
@Component
public class WeeklyReviewExport {

    private final WeeklyReviewStore store;

    public WeeklyReviewExport(WeeklyReviewStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true)
    public List<ExportedWeeklyReview> weeklyReviewsOf(UUID userId) {
        return store.findAllOf(userId);
    }
}
