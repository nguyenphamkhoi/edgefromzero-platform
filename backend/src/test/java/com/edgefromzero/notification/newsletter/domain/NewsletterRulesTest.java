package com.edgefromzero.notification.newsletter.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class NewsletterRulesTest {

    @Test
    void parse_mixedCaseWithSpaces_isTrimmedAndLowerCased() {
        assertThat(NewsletterAddress.parse("  Ada@Example.TEST "))
                .hasValueSatisfying(a -> assertThat(a.value()).isEqualTo("ada@example.test"));
    }

    @Test
    void parse_notAnAddress_isEmpty() {
        for (var input : new String[] {null, "", "ada", "ada@", "@example.test", "ada@example", "a b@example.test"}) {
            assertThat(NewsletterAddress.parse(input)).as(String.valueOf(input)).isEmpty();
        }
    }

    @Test
    void parse_lengthLimits_254AndLocalPart64() {
        var domain = "@" + "d".repeat(63) + "." + "e".repeat(63) + "." + "f".repeat(60) + ".test";
        var local = "a".repeat(254 - domain.length());
        assertThat(local.length()).isLessThanOrEqualTo(64);
        assertThat(NewsletterAddress.parse(local + domain)).isPresent();
        assertThat(NewsletterAddress.parse("a" + local + domain)).isEmpty();
        assertThat(NewsletterAddress.parse("a".repeat(65) + "@example.test")).isEmpty();
    }

    @Test
    void constructor_notNormalised_isRejectedAndToStringHidesTheAddress() {
        assertThatThrownBy(() -> new NewsletterAddress("Ada@example.test"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new NewsletterAddress("ada@example.test").toString()).doesNotContain("ada");
    }

    @Test
    void generate_token_is43Base64UrlCharactersWithItsSha256() {
        var token = ConfirmToken.generate();

        assertThat(token.raw()).matches("[A-Za-z0-9_-]{43}");
        assertThat(token.hash()).matches("[0-9a-f]{64}").isEqualTo(ConfirmToken.hash(token.raw()));
        assertThat(ConfirmToken.generate().raw()).isNotEqualTo(token.raw());
        assertThat(token.toString()).doesNotContain(token.raw());
    }

    @Test
    void plausible_emptyNullOrOverlong_isFalse() {
        assertThat(ConfirmToken.plausible("abc")).isTrue();
        assertThat(ConfirmToken.plausible(null)).isFalse();
        assertThat(ConfirmToken.plausible("")).isFalse();
        assertThat(ConfirmToken.plausible("x".repeat(129))).isFalse();
    }

    @Test
    void sendsConfirmationOnRequest_onlyWhenNotConfirmed() {
        assertThat(SubscriberStatus.PENDING.sendsConfirmationOnRequest()).isTrue();
        assertThat(SubscriberStatus.UNSUBSCRIBED.sendsConfirmationOnRequest()).isTrue();
        assertThat(SubscriberStatus.CONFIRMED.sendsConfirmationOnRequest()).isFalse();
    }
}
