package com.edgefromzero.notification.email.infrastructure;

import com.edgefromzero.notification.email.application.EmailSenderRound;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Job {@code notification.email-sender} (ARCHITECTURE 11): every {@code platform.notification.sender-interval}
 * milliseconds (default 10 000); the value 0 removes the job (tests).
 */
@Component
@ConditionalOnExpression("${platform.notification.sender-interval:10000} > 0")
public class EmailSenderJob {

    private final EmailSenderRound round;

    public EmailSenderJob(EmailSenderRound round) {
        this.round = round;
    }

    @Scheduled(
            fixedDelayString = "${platform.notification.sender-interval:10000}",
            initialDelayString = "${platform.notification.sender-interval:10000}")
    @SchedulerLock(name = "notification.email-sender", lockAtMostFor = "PT5M")
    public void sendDue() {
        round.runRound();
    }
}
