package com.edgefromzero.common.event;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The relay job of each schema, {@code <module>.outbox-relay} (ARCHITECTURE 11), every
 * {@code platform.events.relay-interval} milliseconds; the value 0 removes the jobs (tests). Each job holds the lock of
 * its own schema ({@code <schema>.shedlock}), so two application instances never run the same relay at once.
 */
@Component
@ConditionalOnExpression("${platform.events.relay-interval:1000} != 0")
public class EventRelayJobs {

    private static final String LOCK_AT_MOST = "PT1M";

    private final EventRelay relay;

    public EventRelayJobs(EventRelay relay) {
        this.relay = relay;
    }

    @Scheduled(fixedDelayString = "${platform.events.relay-interval:1000}")
    @SchedulerLock(name = "identity.outbox-relay", lockAtMostFor = LOCK_AT_MOST)
    public void identity() {
        relay.runRound("identity");
    }

    @Scheduled(fixedDelayString = "${platform.events.relay-interval:1000}")
    @SchedulerLock(name = "content.outbox-relay", lockAtMostFor = LOCK_AT_MOST)
    public void content() {
        relay.runRound("content");
    }

    @Scheduled(fixedDelayString = "${platform.events.relay-interval:1000}")
    @SchedulerLock(name = "forum.outbox-relay", lockAtMostFor = LOCK_AT_MOST)
    public void forum() {
        relay.runRound("forum");
    }

    @Scheduled(fixedDelayString = "${platform.events.relay-interval:1000}")
    @SchedulerLock(name = "journal.outbox-relay", lockAtMostFor = LOCK_AT_MOST)
    public void journal() {
        relay.runRound("journal");
    }

    @Scheduled(fixedDelayString = "${platform.events.relay-interval:1000}")
    @SchedulerLock(name = "notification.outbox-relay", lockAtMostFor = LOCK_AT_MOST)
    public void notification() {
        relay.runRound("notification");
    }

    @Scheduled(fixedDelayString = "${platform.events.relay-interval:1000}")
    @SchedulerLock(name = "admin.outbox-relay", lockAtMostFor = LOCK_AT_MOST)
    public void admin() {
        relay.runRound("admin");
    }
}
