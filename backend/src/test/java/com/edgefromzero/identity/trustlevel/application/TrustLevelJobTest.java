package com.edgefromzero.identity.trustlevel.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.edgefromzero.admin.facade.SiteSettingKeys;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.forum.facade.ForumActivity;
import com.edgefromzero.forum.facade.ForumActivity.MemberActivity;
import com.edgefromzero.identity.trustlevel.FakeTrustLevelStore;
import com.edgefromzero.testsupport.FakeSiteSettings;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * IDN-15's job without a database: the pages of 500 by id with one batched facade call each, the moves up and down,
 * the skips, idempotence and the thresholds read from the site settings on each run. The outbox and the audit recorder
 * are mocked boundaries; the forum facade is a stub with exact numbers.
 */
class TrustLevelJobTest {

    private static final Instant NOW = Instant.parse("2026-12-12T02:30:00Z");

    /** The facade as a stub: the numbers a test sets, zeros for everyone else; records every call's ids. */
    static final class StubActivity implements ForumActivity {
        final Map<UUID, MemberActivity> values = new HashMap<>();
        final List<Set<UUID>> calls = new ArrayList<>();

        @Override
        public Map<UUID, MemberActivity> activityOf(Set<UUID> memberIds) {
            if (memberIds.size() > MAX_IDS) {
                throw new IllegalArgumentException("too many ids");
            }
            calls.add(Set.copyOf(memberIds));
            var result = new HashMap<UUID, MemberActivity>();
            memberIds.forEach(id -> result.put(id, values.getOrDefault(id, MemberActivity.NONE)));
            return result;
        }
    }

    private final FakeTrustLevelStore store = new FakeTrustLevelStore();
    private final StubActivity activity = new StubActivity();
    private final FakeSiteSettings settings = new FakeSiteSettings();
    private OutboxPublisher outbox;
    private AuditRecorder audit;
    private TrustLevelJob job;

    @BeforeEach
    void setUp() {
        outbox = mock(OutboxPublisher.class);
        audit = mock(AuditRecorder.class);
        var recompute = new RecomputeTrustLevels(store, activity, outbox, audit, Clock.fixed(NOW, ZoneOffset.UTC));
        job = new TrustLevelJob(recompute, settings);
    }

    private static MemberActivity activity(int readMinutes, long replies, long upheld) {
        return new MemberActivity(0, replies, 0, 0, upheld, 1, readMinutes, null);
    }

    private FakeTrustLevelStore.Row member(int level, Duration age) {
        return store.add("ACTIVE", NOW.minus(age), level, false);
    }

    @Test
    void execute_moreThanOnePage_callsTheFacadeOncePerPageOfAtMost500() {
        for (var i = 0; i < 1001; i++) {
            member(0, Duration.ofDays(1));
        }

        var summary = job.execute();

        assertThat(summary).isEqualTo(new TrustLevelJob.Summary(1001, 0));
        assertThat(activity.calls).extracting(Set::size).containsExactly(500, 500, 1);
        assertThat(activity.calls.stream().flatMap(Set::stream).distinct().count())
                .isEqualTo(1001);
        verifyNoInteractions(outbox, audit);
    }

    @Test
    void execute_activityMeetsOrMissesThresholds_movesUpAndDown() {
        var up = member(0, Duration.ofDays(2));
        activity.values.put(up.id, activity(30, 5, 0));
        var toTwo = member(1, Duration.ofDays(10));
        activity.values.put(toTwo.id, activity(30, 20, 0));
        var down = member(2, Duration.ofDays(30));
        activity.values.put(down.id, activity(30, 20, 1));
        var toZero = member(1, Duration.ofDays(30));
        var stays = member(1, Duration.ofDays(3));
        activity.values.put(stays.id, activity(31, 6, 0));

        var summary = job.execute();

        assertThat(summary.changed()).isEqualTo(4);
        assertThat(up.level).isEqualTo(1);
        assertThat(toTwo.level).isEqualTo(2);
        assertThat(down.level).isEqualTo(1);
        assertThat(toZero.level).isZero();
        assertThat(stays.level).isEqualTo(1);
        verify(outbox, times(4)).publish(eq("identity"), eq(TrustLevelEvents.USER_CHANGED), eq(1), any());
        var entries = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit, times(4)).record(eq("identity"), entries.capture());
        var entry = entries.getAllValues().stream()
                .filter(e -> e.targetId().equals(down.id.toString()))
                .findFirst()
                .orElseThrow();
        assertThat(entry.actorId()).isNull();
        assertThat(entry.actorLabel()).isEqualTo("system");
        assertThat(entry.action()).isEqualTo("user.trust-level-changed");
        assertThat(entry.before()).isEqualTo(Map.of("level", 2, "locked", false));
        assertThat(entry.after()).isEqualTo(Map.of("level", 1, "locked", false));
    }

    @Test
    void execute_skippedAccounts_areNeitherAskedNorChanged() {
        var full = activity(100, 100, 0);
        var regular = store.add("ACTIVE", NOW.minus(Duration.ofDays(30)), 3, false);
        var locked = store.add("ACTIVE", NOW.minus(Duration.ofDays(30)), 0, true);
        var pending = store.add("PENDING_VERIFICATION", NOW.minus(Duration.ofDays(30)), 0, false);
        var leaving = store.add("DELETION_SCHEDULED", NOW.minus(Duration.ofDays(30)), 0, false);
        var deleted = store.add("DELETED", NOW.minus(Duration.ofDays(30)), 1, false);
        for (var row : List.of(regular, locked, pending, leaving, deleted)) {
            activity.values.put(row.id, full);
        }

        var summary = job.execute();

        assertThat(summary).isEqualTo(new TrustLevelJob.Summary(0, 0));
        assertThat(activity.calls).isEmpty();
        assertThat(List.of(regular.level, locked.level, pending.level, leaving.level, deleted.level))
                .containsExactly(3, 0, 0, 0, 1);
        verifyNoInteractions(outbox, audit);
    }

    @Test
    void execute_secondRun_changesNothing() {
        var member = member(0, Duration.ofDays(20));
        activity.values.put(member.id, activity(60, 25, 0));

        assertThat(job.execute().changed()).isEqualTo(1);
        assertThat(job.execute().changed()).isZero();

        assertThat(member.level).isEqualTo(2);
        verify(outbox, times(1)).publish(any(), any(), eq(1), any());
    }

    @Test
    void execute_thresholdsLoweredInSiteSettings_nextRunPromotes() {
        var member = member(0, Duration.ofDays(1));
        activity.values.put(member.id, activity(10, 2, 0));
        assertThat(job.execute().changed()).isZero();

        settings.set(SiteSettingKeys.TRUST_LEVEL1_READ_MINUTES, 10)
                .set(SiteSettingKeys.TRUST_LEVEL1_REPLIES, 2)
                .set(SiteSettingKeys.TRUST_LEVEL1_ACCOUNT_DAYS, 1);

        assertThat(job.execute().changed()).isEqualTo(1);
        assertThat(member.level).isEqualTo(1);
    }

    @Test
    void run_logsCountsOnly_andRecomputes() {
        var member = member(0, Duration.ofDays(5));
        activity.values.put(member.id, activity(30, 5, 0));

        job.run();

        assertThat(member.level).isEqualTo(1);
    }
}
