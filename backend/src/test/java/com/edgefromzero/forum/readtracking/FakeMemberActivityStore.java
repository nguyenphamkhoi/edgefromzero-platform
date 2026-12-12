package com.edgefromzero.forum.readtracking;

import com.edgefromzero.forum.readtracking.application.MemberActivityStore;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** An in-memory {@link MemberActivityStore} with the rules of the SQL: a day per new date, a minute per 60 seconds. */
public class FakeMemberActivityStore implements MemberActivityStore {

    private final Map<UUID, Row> rows = new HashMap<>();

    private static final class Row {
        int days;
        int minutes;
        LocalDate lastSeenOn;
        Instant lastCountedAt;
    }

    @Override
    public void recordVisit(UUID userId, LocalDate day) {
        var row = rows.get(userId);
        if (row == null) {
            row = new Row();
            row.days = 1;
            row.lastSeenOn = day;
            rows.put(userId, row);
        } else if (row.lastSeenOn.isBefore(day)) {
            row.days++;
            row.lastSeenOn = day;
        }
    }

    @Override
    public boolean countReadingMinute(UUID userId, Instant at, Instant countedBy) {
        var row = rows.get(userId);
        if (row == null || (row.lastCountedAt != null && row.lastCountedAt.isAfter(countedBy))) {
            return false;
        }
        row.minutes++;
        row.lastCountedAt = at;
        return true;
    }

    @Override
    public Optional<ExportedActivity> find(UUID userId) {
        var row = rows.get(userId);
        return row == null
                ? Optional.empty()
                : Optional.of(new ExportedActivity(row.days, row.minutes, row.lastSeenOn));
    }

    @Override
    public Map<UUID, ExportedActivity> visitsOf(Collection<UUID> userIds) {
        var result = new HashMap<UUID, ExportedActivity>();
        userIds.forEach(id -> find(id).ifPresent(activity -> result.put(id, activity)));
        return result;
    }

    @Override
    public int delete(UUID userId) {
        return rows.remove(userId) == null ? 0 : 1;
    }
}
