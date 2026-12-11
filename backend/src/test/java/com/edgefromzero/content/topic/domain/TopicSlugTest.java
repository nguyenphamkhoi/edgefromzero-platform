package com.edgefromzero.content.topic.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TopicSlugTest {

    /** The old blog's {@code topicSlug}: lower case, runs outside {@code [a-z0-9]} → one {@code -}, trimmed. */
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "Risk Management|risk-management",
                "Position Sizing|position-sizing",
                "Backtesting|backtesting",
                "Python|python",
                "Market Structure|market-structure",
                "Trading Psychology|trading-psychology",
                "Order Flow & Liquidity|order-flow-liquidity",
                "C++|c",
                "MetaTrader 5|metatrader-5",
                "XAU/USD|xau-usd",
                "  -- Smart Money Concepts (SMC) --  |smart-money-concepts-smc",
                "already-a-slug|already-a-slug"
            })
    void of_topicName_followsTheOldTopicSlugRule(String name, String slug) {
        assertThat(TopicSlug.of(name)).isEqualTo(slug);
    }

    @Test
    void of_noLetterOrDigit_isEmpty() {
        assertThat(TopicSlug.of("???")).isEmpty();
        assertThat(TopicSlug.of("Ö Ü")).isEmpty();
    }

    @Test
    void of_slugLongerThan50_isCutWithoutATrailingDash() {
        var slug = TopicSlug.of("a".repeat(49) + " b");

        assertThat(slug).isEqualTo("a".repeat(49));
        assertThat(TopicSlug.of("İ".repeat(50)))
                .hasSizeLessThanOrEqualTo(TopicSlug.MAX)
                .doesNotEndWith("-");
    }

    @Test
    void of_twoSpellings_shareOneSlug() {
        assertThat(TopicSlug.of("Risk Management")).isEqualTo(TopicSlug.of("risk management!"));
    }
}
