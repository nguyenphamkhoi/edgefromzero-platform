package com.edgefromzero.admin.dashboard.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.edgefromzero.common.event.DeadLetters;
import com.edgefromzero.content.facade.PostStats;
import com.edgefromzero.forum.facade.ForumStats;
import com.edgefromzero.identity.facade.MemberStats;
import com.edgefromzero.notification.facade.EmailStats;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReadDashboardTest {

    private static final Instant NOW = Instant.parse("2026-12-11T00:30:00Z");

    @TempDir
    private Path dir;

    private final DeadLetters deadLetters = mock(DeadLetters.class);
    private final List<LocalDate> viewRanges = new ArrayList<>();
    private int openReportCalls;
    private ReadDashboard dashboard;

    @BeforeEach
    void setUp() {
        var posts = new PostStats() {
            @Override
            public PostCounts counts() {
                return new PostCounts(1, 2, 3, 4, 5);
            }

            @Override
            public long views(LocalDate from, LocalDate to) {
                viewRanges.add(from);
                viewRanges.add(to);
                return 77;
            }
        };
        MemberStats members = () -> new MemberStats.MemberCounts(120, 6);
        var forum = new ForumStats() {
            @Override
            public ForumCounts lastSevenDays() {
                return new ForumCounts(8, 31);
            }

            @Override
            public long openReports() {
                openReportCalls++;
                return 4;
            }
        };
        EmailStats email = () -> new EmailStats.EmailCounts(12, 90, 2);
        var statusFiles =
                new StatusFiles(dir.resolve("b").toString(), dir.resolve("r").toString());
        dashboard = new ReadDashboard(
                members, posts, forum, email, deadLetters, statusFiles, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void readDashboard_withoutEmailHealth_showsTheBasicsAndHidesTheRest() {
        var view = dashboard.readDashboard(false, false);

        assertThat(view.generatedAt()).isEqualTo(NOW);
        assertThat(view.members()).isEqualTo(new DashboardView.DashboardMembers(120, 6));
        assertThat(view.posts()).isEqualTo(new DashboardView.DashboardPosts(4, 2, 3, 77));
        assertThat(view.forum()).isEqualTo(new DashboardView.DashboardForum(8, 31, null));
        assertThat(view.email()).isNull();
        assertThat(view.deadLetters()).isNull();
        assertThat(view.backup()).isNull();
        assertThat(view.restoreTest()).isNull();
        verifyNoInteractions(deadLetters);
        assertThat(openReportCalls).isZero();
    }

    @Test
    void readDashboard_withModerationQueue_showsTheOpenReports() {
        var view = dashboard.readDashboard(false, true);

        assertThat(view.forum()).isEqualTo(new DashboardView.DashboardForum(8, 31, 4L));
        assertThat(view.email()).isNull();
        assertThat(openReportCalls).isEqualTo(1);
    }

    @Test
    void readDashboard_withEmailHealth_showsEmailDeadLettersAndJobStates() {
        var counts = new LinkedHashMap<String, Long>();
        counts.put("identity", 0L);
        counts.put("forum", 3L);
        when(deadLetters.countByModule(DeadLetters.Status.DEAD)).thenReturn(counts);

        var view = dashboard.readDashboard(true, false);

        assertThat(view.email()).isEqualTo(new DashboardView.DashboardEmail(12, 90, 2));
        assertThat(view.deadLetters())
                .containsExactly(
                        new DashboardView.DashboardDeadLetterCount("identity", 0),
                        new DashboardView.DashboardDeadLetterCount("forum", 3));
        assertThat(view.backup()).isEqualTo(new DashboardView.DashboardJobStatus("unknown", null, null));
        assertThat(view.restoreTest()).isEqualTo(new DashboardView.DashboardJobStatus("unknown", null, null));
        assertThat(view.forum().openReports()).isNull();
    }

    @Test
    void readDashboard_views_coverTheSevenUtcDaysUpToToday() {
        dashboard.readDashboard(false, false);

        assertThat(viewRanges).containsExactly(LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 11));
    }
}
