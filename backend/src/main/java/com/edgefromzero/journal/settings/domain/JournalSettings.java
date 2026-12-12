package com.edgefromzero.journal.settings.domain;

/**
 * A Member's journal settings (JRN-05, Phase 3 plan decision 16): whether a complete Plan is required before a Planned
 * trade opens, and the two Rule alert limits JRN-13 checks, minutes after a loss (0–1440) and trades per day (0–100),
 * 0 turning that rule off. A Member without a stored row has {@link #DEFAULTS}.
 */
public record JournalSettings(boolean requirePlan, int minutesAfterLoss, int maxTradesPerDay) {

    public static final int MINUTES_MAX = 1440;
    public static final int TRADES_MAX = 100;

    /** No plan required, 30 minutes after a loss, 3 trades per day. */
    public static final JournalSettings DEFAULTS = new JournalSettings(false, 30, 3);

    public JournalSettings {
        if (minutesAfterLoss < 0 || minutesAfterLoss > MINUTES_MAX) {
            throw new SettingsRejectedException("minutesAfterLoss must be 0 to " + MINUTES_MAX + ".");
        }
        if (maxTradesPerDay < 0 || maxTradesPerDay > TRADES_MAX) {
            throw new SettingsRejectedException("maxTradesPerDay must be 0 to " + TRADES_MAX + ".");
        }
    }
}
