package com.edgefromzero.content.view.application;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CMS-13, the job {@code content.view-rollup}'s work: raw rows of days before today (UTC, from the injected
 * {@link Clock}) are added to the daily totals in batches of {@link #BATCH}, each batch one transaction; afterwards the
 * salts of earlier days are deleted. Today's rows and salt stay. A second run finds nothing to move.
 */
@Service
public class ViewRollup {

    public static final int BATCH = 10_000;

    private final ViewStore views;
    private final Clock clock;

    public ViewRollup(ViewStore views, Clock clock) {
        this.views = views;
        this.clock = clock;
    }

    /** One batch; the number of raw rows moved (fewer than {@link #BATCH}: nothing more to do in this run). */
    @Transactional
    public int rollUpBatch() {
        return views.rollUpBefore(today(), BATCH);
    }

    /** Deletes the salts of earlier days, so their hashes cannot be recomputed; the number deleted. */
    @Transactional
    public int deletePastSalts() {
        return views.deleteSaltsBefore(today());
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
