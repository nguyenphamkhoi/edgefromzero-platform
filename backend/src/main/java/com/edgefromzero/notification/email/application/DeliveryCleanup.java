package com.edgefromzero.notification.email.application;

import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Deletes {@code SENT} deliveries older than 90 days (job {@code notification.delivery-cleanup}). */
@Component
public class DeliveryCleanup {

    static final Duration RETENTION = Duration.ofDays(90);

    private final EmailDeliveries deliveries;
    private final Clock clock;

    DeliveryCleanup(EmailDeliveries deliveries, Clock clock) {
        this.deliveries = deliveries;
        this.clock = clock;
    }

    @Transactional
    public int cleanup() {
        return deliveries.deleteSentBefore(clock.instant().minus(RETENTION));
    }
}
