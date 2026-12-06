package com.edgefromzero.notification.email.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class EmailRulesTest {

    @Test
    void delayAfter_firstThreeFailures_isOneFiveAndThirtyMinutes() {
        assertThat(RetrySchedule.delayAfter(1)).contains(Duration.ofMinutes(1));
        assertThat(RetrySchedule.delayAfter(2)).contains(Duration.ofMinutes(5));
        assertThat(RetrySchedule.delayAfter(3)).contains(Duration.ofMinutes(30));
    }

    @Test
    void delayAfter_fourthFailure_isEmptySoTheDeliveryFails() {
        assertThat(RetrySchedule.delayAfter(4)).isEmpty();
        assertThat(RetrySchedule.delayAfter(0)).isEmpty();
    }

    @Test
    void allows_accountEmailPastTheCap_isAllowed() {
        assertThat(DailyCap.allows(EmailPriority.ACCOUNT, 90, 90)).isTrue();
        assertThat(DailyCap.allows(EmailPriority.ACCOUNT, 500, 90)).isTrue();
    }

    @Test
    void allows_otherPrioritiesAtTheCap_areRefused() {
        for (var priority :
                new EmailPriority[] {EmailPriority.NOTIFICATION, EmailPriority.DIGEST, EmailPriority.NEWSLETTER}) {
            assertThat(DailyCap.allows(priority, 89, 90)).isTrue();
            assertThat(DailyCap.allows(priority, 90, 90)).isFalse();
        }
    }

    @Test
    void remaining_pastTheCap_isZero() {
        assertThat(DailyCap.remaining(10, 90)).isEqualTo(80);
        assertThat(DailyCap.remaining(95, 90)).isZero();
    }
}
