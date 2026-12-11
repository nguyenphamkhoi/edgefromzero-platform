package com.edgefromzero.journal.settings.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.journal.settings.domain.JournalSettings;
import com.edgefromzero.journal.settings.domain.SettingsRejectedException;
import java.time.Clock;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * JRN-05: the signed-in Member's journal settings ({@code JOURNAL_USE}, decision 16), read and written only for the
 * caller. The defaults answer until the Member saves their own. Not audited, no event.
 */
@Service
public class MyJournalSettings {

    private final JournalSettingsStore store;
    private final Clock clock;

    public MyJournalSettings(JournalSettingsStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional(readOnly = true)
    public JournalSettingsView getJournalSettings(UUID member) {
        return JournalSettingsView.of(store.of(member));
    }

    /** Replaces the caller's settings; a value out of its range is {@code 400 VALIDATION_FAILED}. */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public JournalSettingsView saveJournalSettings(
            UUID member, boolean requirePlan, int minutesAfterLoss, int maxTradesPerDay) {
        JournalSettings settings;
        try {
            settings = new JournalSettings(requirePlan, minutesAfterLoss, maxTradesPerDay);
        } catch (SettingsRejectedException rejected) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, rejected.getMessage());
        }
        store.save(member, settings, clock.instant());
        return JournalSettingsView.of(settings);
    }
}
