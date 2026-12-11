package com.edgefromzero.forum.thread.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class BotAgentsTest {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(
            strings = {
                "Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)",
                "facebookexternalhit/1.1",
                "curl/8.5.0",
                "python-requests/2.31",
                "Mozilla/5.0 HeadlessChrome/120.0"
            })
    void isBot_crawlersScriptsAndMissingAgents_isTrue(String agent) {
        assertThat(BotAgents.isBot(agent)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36",
                "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 Mobile/15E148"
            })
    void isBot_browsers_isFalse(String agent) {
        assertThat(BotAgents.isBot(agent)).isFalse();
    }
}
