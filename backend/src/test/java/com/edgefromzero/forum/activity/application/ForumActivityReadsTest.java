package com.edgefromzero.forum.activity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edgefromzero.forum.activity.FakeActivityStore;
import com.edgefromzero.forum.facade.ForumActivity;
import com.edgefromzero.forum.facade.ForumActivity.MemberActivity;
import com.edgefromzero.forum.reaction.domain.ReactionKind;
import com.edgefromzero.forum.readtracking.FakeMemberActivityStore;
import com.edgefromzero.forum.report.application.ReportStore;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * FRM-13: how {@link ForumActivityReads} puts the post counts, the upheld Reports and the Visit data together. Which posts
 * count (hidden, pending, deleted, in a hidden Thread) is decided by the queries and tested per count in
 * {@code ForumActivityIT} against PostgreSQL.
 */
class ForumActivityReadsTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 11);

    private FakeActivityStore posts;
    private ReportStore reports;
    private FakeMemberActivityStore visits;
    private ForumActivity activity;
    private UUID ada;
    private UUID bob;

    @BeforeEach
    void setUp() {
        posts = new FakeActivityStore();
        reports = mock(ReportStore.class);
        visits = new FakeMemberActivityStore();
        activity = new ForumActivityReads(posts, reports, visits);
        ada = UUID.randomUUID();
        bob = UUID.randomUUID();
    }

    @Test
    void activityOf_eachFigure_comesFromItsSource() {
        posts.putCounts(
                ada, new ActivityStore.PostCounts(2, 5, 1, Map.of(ReactionKind.THUMBS_UP, 3L, ReactionKind.LAUGH, 2L)));
        when(reports.upheldAgainst(Set.of(ada))).thenReturn(Map.of(ada, 4L));
        visits.recordVisit(ada, DAY.minusDays(1));
        visits.recordVisit(ada, DAY);
        visits.countReadingMinute(ada, DAY.atStartOfDay().toInstant(java.time.ZoneOffset.UTC), java.time.Instant.MAX);

        var found = activity.activityOf(Set.of(ada));

        assertThat(found).containsExactly(Map.entry(ada, new MemberActivity(2, 5, 5, 1, 4, 2, 1, DAY)));
    }

    @Test
    void activityOf_memberWithoutAnyActivity_getsZerosAndNoLastSeenDay() {
        when(reports.upheldAgainst(anySet())).thenReturn(Map.of());

        var found = activity.activityOf(Set.of(ada));

        assertThat(found).containsExactly(Map.entry(ada, MemberActivity.NONE));
        assertThat(found.get(ada).lastSeenOn()).isNull();
    }

    @Test
    void activityOf_twoMembers_numbersDoNotMixAndOneCallServesBoth() {
        posts.putCounts(ada, new ActivityStore.PostCounts(1, 0, 0, Map.of(ReactionKind.HEART, 1L)));
        posts.putCounts(bob, new ActivityStore.PostCounts(0, 3, 2, Map.of()));
        when(reports.upheldAgainst(Set.of(ada, bob))).thenReturn(Map.of(bob, 1L));
        visits.recordVisit(bob, DAY);

        var found = activity.activityOf(Set.of(ada, bob));

        assertThat(found.get(ada)).isEqualTo(new MemberActivity(1, 0, 1, 0, 0, 0, 0, null));
        assertThat(found.get(bob)).isEqualTo(new MemberActivity(0, 3, 0, 2, 1, 1, 0, DAY));
        assertThat(posts.countCalls).containsExactly(Set.of(ada, bob));
        verify(reports).upheldAgainst(Set.of(ada, bob));
    }

    @Test
    void activityOf_noIds_readsNothing() {
        assertThat(activity.activityOf(Set.of())).isEmpty();
        assertThat(posts.countCalls).isEmpty();
        verify(reports, never()).upheldAgainst(anySet());
    }

    @Test
    void activityOf_moreThanTheLimit_isAProgrammingError() {
        var tooMany = IntStream.range(0, ForumActivity.MAX_IDS + 1)
                .mapToObj(i -> UUID.randomUUID())
                .collect(Collectors.toSet());

        assertThatThrownBy(() -> activity.activityOf(tooMany)).isInstanceOf(IllegalArgumentException.class);
    }
}
