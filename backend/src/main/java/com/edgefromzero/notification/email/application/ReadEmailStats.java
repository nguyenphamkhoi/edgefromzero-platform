package com.edgefromzero.notification.email.application;

import com.edgefromzero.notification.email.domain.DeliveryStatus;
import com.edgefromzero.notification.facade.EmailStats;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link EmailStats} for the dashboard (ADM-03): one query per figure, the cap from the sender's setting. */
@Service
public class ReadEmailStats implements EmailStats {

    private final EmailDeliveries deliveries;
    private final Clock clock;
    private final int dailyLimit;

    ReadEmailStats(EmailDeliveries deliveries, Clock clock, @Value("${platform.mail.daily-limit:90}") int dailyLimit) {
        this.deliveries = deliveries;
        this.clock = clock;
        this.dailyLimit = dailyLimit;
    }

    @Override
    @PreAuthorize("hasAuthority('EMAIL_HEALTH')")
    @Transactional(readOnly = true)
    public EmailCounts counts() {
        var today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
        return new EmailCounts(deliveries.sentOn(today), dailyLimit, deliveries.count(DeliveryStatus.FAILED, null));
    }
}
