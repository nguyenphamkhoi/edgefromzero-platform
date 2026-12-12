package com.edgefromzero.journal.weeklyreview.application;

import com.edgefromzero.journal.weeklyreview.domain.WeekFigures;
import com.edgefromzero.journal.weeklyreview.domain.WeekSnapshot;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A Weekly review in the owner's data export: the week, the snapshot, the owner's texts and the completion. */
public record ExportedWeeklyReview(
        UUID id,
        String isoWeek,
        Instant weekStart,
        Instant weekEnd,
        WeekFigures figures,
        List<WeekSnapshot.TopMistake> topMistakes,
        UUID bestTradeId,
        UUID worstTradeId,
        String notes,
        String focusNextWeek,
        Instant completedAt,
        Instant createdAt,
        Instant updatedAt) {}
