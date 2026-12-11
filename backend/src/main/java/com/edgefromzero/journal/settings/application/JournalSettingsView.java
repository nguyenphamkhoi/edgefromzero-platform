package com.edgefromzero.journal.settings.application;

import com.edgefromzero.journal.settings.domain.JournalSettings;
import io.swagger.v3.oas.annotations.media.Schema;

/** The Member's journal settings as they read them; also their shape in the data export. */
public record JournalSettingsView(
        boolean requirePlan,
        @Schema(minimum = "0", maximum = "1440") int minutesAfterLoss,
        @Schema(minimum = "0", maximum = "100") int maxTradesPerDay) {

    public static JournalSettingsView of(JournalSettings settings) {
        return new JournalSettingsView(settings.requirePlan(), settings.minutesAfterLoss(), settings.maxTradesPerDay());
    }
}
