package com.edgefromzero.forum.facade;

import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * FRM-13: a Member's Forum activity for the Trust levels (IDN-15), Phase 2 decision 21. Counts are queries over the
 * forum's rows (no counter table): only visible, not deleted posts in visible Threads count. Visit data and upheld Reports
 * are personal and leave the forum only through this facade, never through a public endpoint. Read only, one batched call
 * per set of Members, in the caller's transaction.
 */
public interface ForumActivity {

    /** The most ids one call takes; a caller with more Members calls once per batch. */
    int MAX_IDS = 500;

    /**
     * The Forum activity of every id in {@code memberIds}: every id gets an entry, zeros (and a null {@code lastSeenOn})
     * for a Member without any. More than {@link #MAX_IDS} ids is a programming error ({@link IllegalArgumentException}).
     */
    Map<UUID, MemberActivity> activityOf(Set<UUID> memberIds);

    /**
     * {@code threads} and {@code replies}: the Member's visible, not deleted ones in visible Threads;
     * {@code reactionsReceived}: the Reactions on those posts; {@code acceptedAnswers}: those Replies that are a visible
     * Thread's Accepted answer; {@code upheldReports}: the Report decisions that upheld Reports on the Member's Threads,
     * Replies or the Member themself; {@code daysVisited}, {@code readMinutes}, {@code lastSeenOn}: the Visit data.
     */
    record MemberActivity(
            long threads,
            long replies,
            long reactionsReceived,
            long acceptedAnswers,
            long upheldReports,
            int daysVisited,
            int readMinutes,
            @Nullable LocalDate lastSeenOn) {

        public static final MemberActivity NONE = new MemberActivity(0, 0, 0, 0, 0, 0, 0, null);
    }
}
