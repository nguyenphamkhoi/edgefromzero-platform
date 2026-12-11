package com.edgefromzero.forum.readtracking.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.forum.readtracking.FakeMemberActivityStore;
import com.edgefromzero.forum.readtracking.FakeReadStateStore;
import com.edgefromzero.forum.thread.application.ThreadErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReadTrackingTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

    private FakeReadStateStore states;
    private FakeMemberActivityStore activity;
    private MovableClock clock;
    private ReadTracking tracking;
    private UUID member;
    private UUID threadId;

    /** A clock the test moves forward, as {@code Clock.fixed} cannot. */
    private static final class MovableClock extends Clock {
        private Instant now = NOW;

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @BeforeEach
    void setUp() {
        states = new FakeReadStateStore();
        activity = new FakeMemberActivityStore();
        clock = new MovableClock();
        tracking = new ReadTracking(states, activity, clock);
        member = UUID.randomUUID();
        threadId = UUID.randomUUID();
        states.threads.put(7L, new ReadStateStore.SeenThread(threadId, 12));
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    private MemberActivityStore.ExportedActivity visits() {
        return activity.find(member).orElseThrow();
    }

    @Test
    void markThreadSeen_forwardThenOlder_keepsTheHighestPosition() {
        tracking.markThreadSeen(member, 7, 5);
        tracking.markThreadSeen(member, 7, 9);
        tracking.markThreadSeen(member, 7, 3);

        assertThat(states.position(member, threadId)).isEqualTo(9);
    }

    @Test
    void markThreadSeen_firstPostOnlyAndHighestShownReply_areAccepted() {
        tracking.markThreadSeen(member, 7, 0);
        assertThat(states.position(member, threadId)).isZero();

        tracking.markThreadSeen(member, 7, 12);
        assertThat(states.position(member, threadId)).isEqualTo(12);
    }

    @Test
    void markThreadSeen_negativeOrAboveTheHighestShownReply_isValidationFailed() {
        assertCode(() -> tracking.markThreadSeen(member, 7, -1), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> tracking.markThreadSeen(member, 7, 13), CommonErrorCode.VALIDATION_FAILED);
        assertThat(states.position(member, threadId)).isNull();
        assertThat(activity.find(member)).isEmpty();
    }

    @Test
    void markThreadSeen_unknownOrHiddenThread_isThreadNotFound() {
        assertCode(() -> tracking.markThreadSeen(member, 404, 0), ThreadErrorCode.THREAD_NOT_FOUND);
        assertThat(activity.find(member)).isEmpty();
    }

    @Test
    void markThreadSeen_firstPing_countsADayAndAMinute() {
        tracking.markThreadSeen(member, 7, 1);

        assertThat(visits()).isEqualTo(new MemberActivityStore.ExportedActivity(1, 1, LocalDate.of(2026, 12, 11)));
    }

    @Test
    void markThreadSeen_after59Seconds_countsNoMinute_after60Seconds_countsOne() {
        tracking.markThreadSeen(member, 7, 1);

        clock.now = NOW.plusSeconds(59);
        tracking.markThreadSeen(member, 7, 1);
        assertThat(visits().readMinutes()).isEqualTo(1);

        clock.now = NOW.plusSeconds(60);
        tracking.markThreadSeen(member, 7, 1);
        assertThat(visits().readMinutes()).isEqualTo(2);
        assertThat(visits().daysVisited()).isEqualTo(1);
    }

    @Test
    void markThreadSeen_aNewUtcDay_addsADay() {
        tracking.markThreadSeen(member, 7, 1);
        clock.now = Instant.parse("2026-12-12T00:00:01Z");
        tracking.markThreadSeen(member, 7, 1);
        clock.now = Instant.parse("2026-12-12T09:00:00Z");
        tracking.markThreadSeen(member, 7, 1);

        assertThat(visits().daysVisited()).isEqualTo(2);
        assertThat(visits().lastSeenOn()).isEqualTo(LocalDate.of(2026, 12, 12));
    }

    @Test
    void threadStarted_author_startsAtZero() {
        tracking.threadStarted(member, threadId, NOW);

        assertThat(states.position(member, threadId)).isZero();
    }

    @Test
    void replyPosted_movesTheAuthorThroughTheStore() {
        tracking.replyPosted(member, threadId, 4, NOW);

        assertThat(states.authorMoves).containsExactly(member + "@" + threadId + "#4");
    }

    @Test
    void readStatesOf_guestOrNoThreads_isEmptyWithoutAQuery_memberGetsEveryThread() {
        states.unread.put(threadId, 3);

        assertThat(tracking.readStatesOf(null, List.of(threadId))).isEmpty();
        assertThat(tracking.readStatesOf(member, List.of())).isEmpty();
        assertThat(tracking.readStatesOf(member, List.of(threadId))).containsEntry(threadId, new ReadState(null, 3));
    }

    @Test
    void firstUnreadOf_guestIsNull_memberGetsTheStoresAnswer() {
        states.firstUnread.put(threadId, new FirstUnread(21, 1));

        assertThat(tracking.firstUnreadOf(null, threadId)).isNull();
        assertThat(tracking.firstUnreadOf(member, threadId)).isEqualTo(new FirstUnread(21, 1));
        assertThat(tracking.firstUnreadOf(member, UUID.randomUUID())).isNull();
    }

    @Test
    void eraseMember_deletesPositionsAndVisitDataOfThatMemberOnly() {
        var other = UUID.randomUUID();
        tracking.markThreadSeen(member, 7, 2);
        tracking.markThreadSeen(other, 7, 2);

        tracking.eraseMember(member);

        assertThat(states.position(member, threadId)).isNull();
        assertThat(activity.find(member)).isEmpty();
        assertThat(states.position(other, threadId)).isEqualTo(2);
        assertThat(activity.find(other)).isPresent();
    }
}
