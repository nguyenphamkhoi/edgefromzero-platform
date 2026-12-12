package com.edgefromzero.journal.weeklyreview.application;

import com.edgefromzero.identity.facade.MemberTimeZones;
import com.edgefromzero.journal.weeklyreview.domain.IsoWeek;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashSet;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * The work of the job {@code journal.weekly-review} (JRN-11, Phase 3 plan decision 25): for each Member with a
 * {@code CLOSED} Trade entered in the last {@link #LOOK_BACK} (batches of {@value #BATCH} by id), the previous ISO week
 * in the Member's time zone ({@code identity.facade.MemberTimeZones}) once their local time has passed Monday 06:00
 * ({@link IsoWeek#dueAt}); a Member without such a review and with a Closed trade entered that week gets it, each in its
 * own transaction with its {@code journal.weekly-review.due} ({@link WeeklyReviewCreation#createDue}). A second run
 * creates nothing more.
 */
@Service
public class DueWeeklyReviews {

    public static final int BATCH = 200;

    /**
     * How far back a candidate's Trades are looked for: the previous week starts at most 14 days before now in any
     * zone (Monday 00:00 of last week, seen late on Sunday), plus a day for offsets and daylight saving.
     */
    static final Duration LOOK_BACK = Duration.ofDays(15);

    private final WeeklyReviewStore store;
    private final MemberTimeZones zones;
    private final WeeklyReviewCreation creation;
    private final Clock clock;

    public DueWeeklyReviews(
            WeeklyReviewStore store, MemberTimeZones zones, WeeklyReviewCreation creation, Clock clock) {
        this.store = store;
        this.zones = zones;
        this.creation = creation;
        this.clock = clock;
    }

    /** One run at the {@link Clock}'s instant; the number of reviews created. */
    public int run() {
        return run(clock.instant());
    }

    /** One run as at {@code now}; the number of reviews created. */
    public int run(Instant now) {
        var created = 0;
        UUID after = null;
        while (true) {
            var members = store.membersWithClosedTrades(now.minus(LOOK_BACK), now, after, BATCH);
            if (members.isEmpty()) {
                return created;
            }
            var memberZones = zones.of(new LinkedHashSet<>(members));
            for (var member : members) {
                var zone = memberZones.getOrDefault(member, ZoneOffset.UTC);
                var week = IsoWeek.dueAt(now, zone);
                if (week.isPresent()
                        && !store.exists(member, week.get())
                        && creation.createDue(member, week.get(), zone).isPresent()) {
                    created++;
                }
            }
            if (members.size() < BATCH) {
                return created;
            }
            after = members.getLast();
        }
    }
}
