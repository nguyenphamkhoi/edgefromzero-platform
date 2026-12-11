package com.edgefromzero.journal.settings.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.journal.settings.FakeJournalSettingsStore;
import com.edgefromzero.journal.settings.domain.JournalSettings;
import com.edgefromzero.journal.settings.domain.SettingsRejectedException;
import java.time.Clock;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** JRN-05's settings: the defaults, the ranges and the export and deletion part. */
class MyJournalSettingsTest {

    private final FakeJournalSettingsStore store = new FakeJournalSettingsStore();
    private final MyJournalSettings settings = new MyJournalSettings(store, Clock.systemUTC());
    private final UUID ada = UUID.randomUUID();

    @Test
    void getJournalSettings_nothingStored_answersTheDefaults() {
        assertThat(settings.getJournalSettings(ada)).isEqualTo(new JournalSettingsView(false, 30, 3));
    }

    @Test
    void saveJournalSettings_inRange_isStoredAndReadBack() {
        var saved = settings.saveJournalSettings(ada, true, 0, 100);

        assertThat(saved).isEqualTo(new JournalSettingsView(true, 0, 100));
        assertThat(settings.getJournalSettings(ada)).isEqualTo(saved);
        assertThat(settings.saveJournalSettings(ada, false, 1440, 0))
                .isEqualTo(new JournalSettingsView(false, 1440, 0));
    }

    @Test
    void saveJournalSettings_outOfRange_isValidationFailedAndStoresNothing() {
        for (var call : new Runnable[] {
            () -> settings.saveJournalSettings(ada, true, -1, 3),
            () -> settings.saveJournalSettings(ada, true, 1441, 3),
            () -> settings.saveJournalSettings(ada, true, 30, -1),
            () -> settings.saveJournalSettings(ada, true, 30, 101)
        }) {
            assertThatThrownBy(call::run)
                    .isInstanceOfSatisfying(
                            BusinessException.class,
                            e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
        }
        assertThat(store.rows).isEmpty();
    }

    @Test
    void journalSettings_outOfRange_isRejected() {
        assertThatThrownBy(() -> new JournalSettings(false, 2000, 3)).isInstanceOf(SettingsRejectedException.class);
        assertThat(JournalSettings.DEFAULTS).isEqualTo(new JournalSettings(false, 30, 3));
    }

    @Test
    void data_exportsTheStoredRowOrNull_andErasesItOnce() {
        var data = new JournalSettingsData(store);
        assertThat(data.settingsOf(ada)).isNull();
        settings.saveJournalSettings(ada, true, 15, 2);

        assertThat(data.settingsOf(ada)).isEqualTo(new JournalSettingsView(true, 15, 2));
        assertThat(data.eraseOf(ada)).isEqualTo(1);
        assertThat(data.eraseOf(ada)).isZero();
    }
}
