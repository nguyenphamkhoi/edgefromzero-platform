package com.edgefromzero.identity.trustlevel.application;

import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.forum.facade.ForumActivity;
import com.edgefromzero.identity.IdentityModuleConfig;
import com.edgefromzero.identity.trustlevel.domain.TrustLevels;
import com.edgefromzero.identity.trustlevel.domain.TrustLevels.Setting;
import com.edgefromzero.identity.trustlevel.domain.TrustThresholds;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IDN-15: recomputes the trust levels of one page of accounts from their Forum activity, in one short transaction: one
 * batched {@link ForumActivity} call, then per changed account the row, the {@code identity.user.changed} event and the
 * audit entry (actor {@code system}).
 */
@Service
public class RecomputeTrustLevels {

    public static final int PAGE_SIZE = ForumActivity.MAX_IDS;
    static final String SYSTEM = "system";

    /** {@code lastId} is null when the page was empty; a page shorter than {@link #PAGE_SIZE} is the last one. */
    public record PageResult(@Nullable UUID lastId, int checked, int changed) {}

    private final TrustLevelStore store;
    private final ForumActivity activity;
    private final OutboxPublisher outbox;
    private final AuditRecorder audit;
    private final Clock clock;

    public RecomputeTrustLevels(
            TrustLevelStore store, ForumActivity activity, OutboxPublisher outbox, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.activity = activity;
        this.outbox = outbox;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public PageResult recomputePage(@Nullable UUID afterId, TrustThresholds thresholds) {
        var candidates = store.candidatesAfter(afterId, PAGE_SIZE);
        if (candidates.isEmpty()) {
            return new PageResult(null, 0, 0);
        }
        var ids = candidates.stream()
                .map(TrustLevelStore.Candidate::id)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        var activities = activity.activityOf(ids);
        var now = clock.instant();
        var changed = 0;
        for (var candidate : candidates) {
            var forum = activities.getOrDefault(candidate.id(), ForumActivity.MemberActivity.NONE);
            var level = TrustLevels.computed(
                    thresholds,
                    forum.readMinutes(),
                    forum.replies(),
                    forum.upheldReports(),
                    accountDays(candidate.createdAt(), now));
            if (level != candidate.level() && store.updateComputed(candidate.id(), candidate.level(), level, now)) {
                record(candidate.id(), new Setting(candidate.level(), false), new Setting(level, false), now);
                changed++;
            }
        }
        return new PageResult(candidates.getLast().id(), candidates.size(), changed);
    }

    private void record(UUID userId, Setting before, Setting after, Instant now) {
        outbox.publish(IdentityModuleConfig.SCHEMA, TrustLevelEvents.USER_CHANGED, 1, TrustLevelEvents.changed(userId));
        audit.record(
                IdentityModuleConfig.SCHEMA,
                new AuditEntry(
                        null,
                        SYSTEM,
                        TrustLevelEvents.AUDIT_ACTION,
                        "user",
                        userId.toString(),
                        null,
                        TrustLevelEvents.state(before),
                        TrustLevelEvents.state(after),
                        now));
    }

    private static long accountDays(Instant createdAt, Instant now) {
        return createdAt.isAfter(now) ? 0 : Duration.between(createdAt, now).toDays();
    }
}
