package com.edgefromzero.notification.newsletter.kitimport.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class KitStatusTest {

    @ParameterizedTest
    @CsvSource({
        "active, CONFIRMED",
        "confirmed, CONFIRMED",
        "cold, CONFIRMED",
        "' Active ', CONFIRMED",
        "unsubscribed, UNSUBSCRIBED",
        "cancelled, UNSUBSCRIBED",
        "canceled, UNSUBSCRIBED",
        "bounced, UNSUBSCRIBED",
        "complained, UNSUBSCRIBED",
        "blocked, UNSUBSCRIBED",
        "INACTIVE, UNSUBSCRIBED",
        "unconfirmed, SKIPPED",
        "pending, SKIPPED"
    })
    void parse_knownValue_mapsByDecision16(String value, KitStatus expected) {
        assertThat(KitStatus.parse(value)).contains(expected);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "subscribed", "deleted", "a@example.test"})
    void parse_otherValue_empty(String value) {
        assertThat(KitStatus.parse(value)).isEmpty();
    }
}
