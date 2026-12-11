package com.edgefromzero.journal.settings.infrastructure;

import com.edgefromzero.journal.settings.application.JournalSettingsStore;
import com.edgefromzero.journal.settings.domain.JournalSettings;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcJournalSettingsStore implements JournalSettingsStore {

    private final JdbcTemplate jdbc;

    JdbcJournalSettingsStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<JournalSettings> find(UUID userId) {
        return jdbc
                .query(
                        "SELECT require_plan, minutes_after_loss, max_trades_per_day FROM journal.rule_settings"
                                + " WHERE user_id = ?",
                        (rs, row) -> new JournalSettings(
                                rs.getBoolean("require_plan"),
                                rs.getInt("minutes_after_loss"),
                                rs.getInt("max_trades_per_day")),
                        userId)
                .stream()
                .findFirst();
    }

    @Override
    public void save(UUID userId, JournalSettings settings, Instant now) {
        jdbc.update(
                "INSERT INTO journal.rule_settings (user_id, require_plan, minutes_after_loss, max_trades_per_day,"
                        + " updated_at) VALUES (?, ?, ?, ?, ?)"
                        + " ON CONFLICT (user_id) DO UPDATE SET require_plan = EXCLUDED.require_plan,"
                        + " minutes_after_loss = EXCLUDED.minutes_after_loss,"
                        + " max_trades_per_day = EXCLUDED.max_trades_per_day, updated_at = EXCLUDED.updated_at",
                userId,
                settings.requirePlan(),
                settings.minutesAfterLoss(),
                settings.maxTradesPerDay(),
                Timestamp.from(now));
    }

    @Override
    public int deleteOf(UUID userId) {
        return jdbc.update("DELETE FROM journal.rule_settings WHERE user_id = ?", userId);
    }
}
